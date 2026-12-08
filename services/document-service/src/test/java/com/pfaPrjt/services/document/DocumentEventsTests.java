package com.pfaPrjt.services.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;

import tools.jackson.databind.JsonNode;

/**
 * Events published on document.events (outbox) and results consumed from
 * document.processing.results, as described in contracts/events/. The Ingestion Worker does not
 * exist yet: the tests play its part by sending results.
 */
class DocumentEventsTests extends IntegrationTestSupport {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Test
    void uploadPublishesUploadedAndProcessingRequested() throws Exception {
        UUID id = UUID.fromString(uploadedId(manager, TestFiles.file("Règlement.pdf", TestFiles.pdf()),
                "RESTRICTED", "scolarite"));

        assertThat(eventTypes(id)).containsExactly("DocumentUploaded", "DocumentProcessingRequested");

        JsonNode envelope = event(id, "DocumentProcessingRequested");
        assertThat(envelope.get("producer").asString()).isEqualTo("document-service");
        assertThat(envelope.get("eventVersion").asInt()).isEqualTo(1);
        JsonNode payload = envelope.get("payload");
        String storageKey = jdbc.queryForObject("select storage_key from document_version where document_id = ?",
                String.class, id);
        assertThat(payload.get("documentId").asString()).isEqualTo(id.toString());
        assertThat(payload.get("versionNumber").asInt()).isEqualTo(1);
        assertThat(payload.get("storageKey").asString()).isEqualTo(storageKey);
        assertThat(payload.get("contentType").asString()).isEqualTo("application/pdf");
        assertThat(payload.get("sha256").asString()).hasSize(64);
        assertThat(payload.get("visibility").asString()).isEqualTo("RESTRICTED");
        assertThat(payload.get("departmentCode").asString()).isEqualTo("scolarite");
        assertThat(payload.get("categoryCode").asString()).isEqualTo("reglements");
        assertThat(payload.get("reason").asString()).isEqualTo("UPLOAD");
        assertThat(payload.get("requestedBy").asString()).isEqualTo(managerId.toString());

        // The publisher sends them to Kafka.
        await().atMost(WAIT).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "select count(*) from outbox_event where message_key = ? and published_at is null",
                Integer.class, id.toString())).isZero());
    }

    @Test
    void everyChangeIsPublished() throws Exception {
        UUID id = UUID.fromString(uploadedId(manager, TestFiles.file("Guide.txt", TestFiles.text()), "PUBLIC", null));

        mvc.perform(put(URL + "/" + id).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("title", "Guide 2027", "categoryCode", "vie-etudiante"))))
                .andExpect(status().isOk());
        mvc.perform(multipart(URL + "/" + id + "/versions").file(TestFiles.file("Guide v2.pdf", TestFiles.pdf()))
                .header("Authorization", bearer(manager))).andExpect(status().isCreated());
        mvc.perform(put(URL + "/" + id + "/access").header("Authorization", bearer(manager))
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("visibility", "RESTRICTED", "departmentCode", "info"))))
                .andExpect(status().isOk());
        mvc.perform(delete(URL + "/" + id).header("Authorization", bearer(manager))).andExpect(status().isNoContent());

        assertThat(eventTypes(id)).containsExactly("DocumentUploaded", "DocumentProcessingRequested",
                "DocumentMetadataUpdated", "DocumentProcessingRequested", "DocumentAccessChanged", "DocumentDeleted");

        JsonNode newVersion = events(id, "DocumentProcessingRequested").get(1).get("payload");
        assertThat(newVersion.get("versionNumber").asInt()).isEqualTo(2);
        assertThat(newVersion.get("reason").asString()).isEqualTo("NEW_VERSION");
        assertThat(newVersion.get("title").asString()).isEqualTo("Guide 2027");

        JsonNode access = event(id, "DocumentAccessChanged").get("payload");
        assertThat(access.get("visibility").asString()).isEqualTo("RESTRICTED");
        assertThat(access.get("departmentCode").asString()).isEqualTo("info");
        assertThat(access.get("previousVisibility").asString()).isEqualTo("PUBLIC");
        assertThat(access.get("previousDepartmentCode").isNull()).isTrue();
    }

    @Test
    void indexingResultsUpdateTheStatus() throws Exception {
        UUID id = UUID.fromString(uploadedId(manager, TestFiles.file("Calendrier.pdf", TestFiles.pdf()), "PUBLIC", null));

        UUID eventId = sendResult("DocumentIndexed", Map.of("documentId", id.toString(), "versionNumber", 1,
                "chunkCount", 12));
        await().atMost(WAIT).untilAsserted(() -> assertThat(indexingStatus(id)).isEqualTo("INDEXED"));

        // A redelivery is ignored (idempotent consumer).
        jdbc.update("update document set indexing_status = 'PENDING' where id = ?", id);
        sendResult(eventId, "DocumentIndexed", Map.of("documentId", id.toString(), "versionNumber", 1));
        UUID marker = sendResult("SomethingElse", Map.of("documentId", id.toString()));
        await().atMost(WAIT).until(() -> processed(marker));
        assertThat(indexingStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void failedDocumentsCanBeResubmitted() throws Exception {
        UUID id = UUID.fromString(uploadedId(manager, TestFiles.file("Scan.pdf", TestFiles.pdf()), "PUBLIC", null));

        // Retry is only for failed documents.
        mvc.perform(post(URL + "/" + id + "/reindex").header("Authorization", bearer(manager)))
                .andExpect(status().isConflict());

        sendResult("DocumentProcessingFailed", Map.of("documentId", id.toString(), "versionNumber", 1,
                "reason", "No extractable text (scanned image?)", "retryable", false));
        await().atMost(WAIT).untilAsserted(() -> assertThat(indexingStatus(id)).isEqualTo("FAILED"));
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.indexingError").value("No extractable text (scanned image?)"));
        mvc.perform(get(URL).param("indexingStatus", "FAILED").header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.totalElements").value(1));

        mvc.perform(post(URL + "/" + id + "/reindex").header("Authorization", bearer(student)))
                .andExpect(status().isForbidden());
        mvc.perform(post(URL + "/" + id + "/reindex").header("Authorization", bearer(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexingStatus").value("PENDING"))
                .andExpect(jsonPath("$.indexingError").doesNotExist());
        List<JsonNode> requests = events(id, "DocumentProcessingRequested");
        assertThat(requests).hasSize(2);
        assertThat(requests.get(1).get("payload").get("reason").asString()).isEqualTo("RETRY");
    }

    @Test
    void resultsForAnOlderVersionOrAMalformedMessageAreIgnored() throws Exception {
        UUID id = UUID.fromString(uploadedId(manager, TestFiles.file("Doc.txt", TestFiles.text()), "PUBLIC", null));
        mvc.perform(multipart(URL + "/" + id + "/versions").file(TestFiles.file("Doc v2.txt", TestFiles.text()))
                .header("Authorization", bearer(manager))).andExpect(status().isCreated());

        kafka.send("document.processing.results", id.toString(), "{not json").get();
        UUID stale = sendResult("DocumentIndexed", Map.of("documentId", id.toString(), "versionNumber", 1));
        await().atMost(WAIT).until(() -> processed(stale));
        assertThat(indexingStatus(id)).isEqualTo("PENDING");

        sendResult("DocumentIndexed", Map.of("documentId", id.toString(), "versionNumber", 2));
        await().atMost(WAIT).untilAsserted(() -> assertThat(indexingStatus(id)).isEqualTo("INDEXED"));

        // Unknown document: recorded as processed, nothing else.
        UUID unknown = sendResult("DocumentIndexed", Map.of("documentId", UUID.randomUUID().toString(),
                "versionNumber", 1));
        await().atMost(WAIT).until(() -> processed(unknown));
    }

    // ---------------------------------------------------------------- helpers

    private UUID sendResult(String eventType, Map<String, Object> payload) throws Exception {
        return sendResult(UUID.randomUUID(), eventType, payload);
    }

    /** Sends a message shaped like the Ingestion Worker's (contracts/events/document.processing.results.md). */
    private UUID sendResult(UUID eventId, String eventType, Map<String, Object> payload) throws Exception {
        Map<String, Object> envelope = Map.of(
                "eventId", eventId.toString(),
                "eventType", eventType,
                "eventVersion", 1,
                "occurredAt", Instant.now().toString(),
                "producer", "ingestion-worker",
                "payload", payload);
        kafka.send("document.processing.results", String.valueOf(payload.get("documentId")), toJson(envelope)).get();
        return eventId;
    }

    private boolean processed(UUID eventId) {
        return jdbc.queryForObject("select count(*) from processed_event where event_id = ?", Integer.class, eventId) == 1;
    }

    private String indexingStatus(UUID id) {
        return jdbc.queryForObject("select indexing_status from document where id = ?", String.class, id);
    }

    private List<String> eventTypes(UUID documentId) {
        return jdbc.queryForList("select event_type from outbox_event where message_key = ? order by created_at",
                String.class, documentId.toString());
    }

    private List<JsonNode> events(UUID documentId, String eventType) {
        return jdbc.queryForList("select payload from outbox_event where message_key = ? and event_type = ?"
                + " order by created_at", String.class, documentId.toString(), eventType)
                .stream().map(json::readTree).toList();
    }

    private JsonNode event(UUID documentId, String eventType) {
        return events(documentId, eventType).getFirst();
    }
}
