package com.pfaPrjt.services.reporting;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class})
class ReportingServiceTests {

    private static final String URL = "/api/v1/reports/overview";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private final UUID adminId = UUID.randomUUID();
    private String admin;

    @BeforeEach
    void clean() {
        jdbc.execute("truncate processed_event, request_fact, user_fact, document_fact, assistant_answer");
        admin = TestTokens.token(adminId, "report:read:all");
    }

    // ---- requests ----------------------------------------------------------------------------

    @Test
    void requestStatisticsFollowTheWorkflow() throws Exception {
        Instant t0 = Instant.now().minus(Duration.ofHours(5));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID manager = UUID.randomUUID();
        publish("request.events", a, "RequestSubmitted", submitted(a, "info", "reclamation-note"), t0);
        publish("request.events", b, "RequestSubmitted", submitted(b, "math", "releve-notes"), t0);
        publish("request.events", a, "RequestAssigned", request(a, "info", "reclamation-note")
                .put("status", "SUBMITTED").put("assigneeId", manager.toString()), t0.plusSeconds(60));
        publish("request.events", a, "RequestStatusChanged", changed(a, "SUBMITTED", "UNDER_REVIEW", t0.plusSeconds(120)),
                t0.plusSeconds(120));
        publish("request.events", a, "RequestStatusChanged", changed(a, "UNDER_REVIEW", "APPROVED",
                t0.plus(Duration.ofHours(2))), t0.plus(Duration.ofHours(2)));
        awaitRows("request_fact where status = 'APPROVED'", 1);

        overview(admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope.all").value(true))
                .andExpect(jsonPath("$.requests.total").value(2))
                .andExpect(jsonPath("$.requests.byStatus.APPROVED").value(1))
                .andExpect(jsonPath("$.requests.byStatus.SUBMITTED").value(1))
                .andExpect(jsonPath("$.requests.byStatus.CLOSED").value(0))
                .andExpect(jsonPath("$.requests.open").value(1))
                .andExpect(jsonPath("$.requests.unassigned").value(1))
                .andExpect(jsonPath("$.requests.decided").value(1))
                .andExpect(jsonPath("$.requests.averageDecisionHours").value(2.0))
                .andExpect(jsonPath("$.requests.byType", hasSize(2)))
                .andExpect(jsonPath("$.requests.byDepartment", hasSize(2)))
                .andExpect(jsonPath("$.requests.submittedPerDay", hasSize(30)));
    }

    @Test
    void aDuplicateOrOlderEventChangesNothing() throws Exception {
        Instant t0 = Instant.now().minus(Duration.ofHours(1));
        UUID a = UUID.randomUUID();
        UUID submittedId = publish("request.events", a, "RequestSubmitted", submitted(a, "info", "releve-notes"), t0);
        publish("request.events", a, "RequestStatusChanged", changed(a, "SUBMITTED", "REJECTED", t0.plusSeconds(600)),
                t0.plusSeconds(600));
        awaitRows("request_fact where status = 'REJECTED'", 1);

        // The same event again, then an event older than the last change (e.g. a DLT replay).
        publish("request.events", a, submittedId, "RequestSubmitted", submitted(a, "info", "releve-notes"), t0);
        publish("request.events", a, "RequestStatusChanged", changed(a, "SUBMITTED", "UNDER_REVIEW",
                t0.plusSeconds(300)), t0.plusSeconds(300));
        awaitRows("processed_event", 3);

        overview(admin)
                .andExpect(jsonPath("$.requests.total").value(1))
                .andExpect(jsonPath("$.requests.byStatus.REJECTED").value(1))
                .andExpect(jsonPath("$.requests.byStatus.UNDER_REVIEW").value(0));
    }

    // ---- scope -------------------------------------------------------------------------------

    @Test
    void aDepartmentManagerOnlySeesTheirDepartments() throws Exception {
        Instant t0 = Instant.now().minusSeconds(60);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        publish("request.events", a, "RequestSubmitted", submitted(a, "info", "reclamation-note"), t0);
        publish("request.events", b, "RequestSubmitted", submitted(b, "math", "reclamation-note"), t0);
        UUID student = UUID.randomUUID();
        publish("user.events", student, "UserRegistered", user(student, "STUDENT", "math"), t0);
        awaitRows("request_fact", 2);
        awaitRows("user_fact", 1);

        String infoManager = TestTokens.scopedToken(UUID.randomUUID(), List.of("info"), "report:read:department");
        overview(infoManager)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope.all").value(false))
                .andExpect(jsonPath("$.requests.total").value(1))
                .andExpect(jsonPath("$.requests.byDepartment[0].departmentCode").value("info"))
                .andExpect(jsonPath("$.users.total").value(0))
                .andExpect(jsonPath("$.assistant").value(nullValue()));

        String noDepartment = TestTokens.token(UUID.randomUUID(), "report:read:department");
        overview(noDepartment).andExpect(status().isOk()).andExpect(jsonPath("$.requests.total").value(0));
    }

    @Test
    void accessRules() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        overview(TestTokens.token(UUID.randomUUID(), "request:read:all")).andExpect(status().isForbidden());
        mvc.perform(get(URL).param("days", "3").header("Authorization", "Bearer " + admin))
                .andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("days", "7").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests.submittedPerDay", hasSize(7)));
    }

    // ---- users, documents, assistant ---------------------------------------------------------

    @Test
    void usersAreCountedWhateverTheOrderOfTheirEvents() throws Exception {
        Instant t0 = Instant.now().minusSeconds(60);
        UUID early = UUID.randomUUID();
        UUID pending = UUID.randomUUID();
        // The account event is read before the profile event (two topics).
        publish("identity.events", early, "AccountActivated", node().put("userId", early.toString()), t0.plusSeconds(5));
        publish("user.events", early, "UserRegistered", user(early, "STUDENT", "info"), t0);
        publish("user.events", pending, "UserRegistered", user(pending, "TEACHER", "info"), t0);
        awaitRows("user_fact where user_type is not null", 2);

        overview(admin)
                .andExpect(jsonPath("$.users.total").value(2))
                .andExpect(jsonPath("$.users.byType.STUDENT").value(1))
                .andExpect(jsonPath("$.users.byType.TEACHER").value(1))
                .andExpect(jsonPath("$.users.byAccountStatus.ACTIVE").value(1))
                .andExpect(jsonPath("$.users.byAccountStatus.PENDING_ACTIVATION").value(1));
    }

    @Test
    void documentIndexingFollowsTheCurrentVersion() throws Exception {
        Instant t0 = Instant.now().minusSeconds(600);
        UUID doc = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        publish("document.events", doc, "DocumentUploaded", document(doc, 1), t0);
        publish("document.events", doc, "DocumentProcessingRequested", document(doc, 1), t0);
        publish("document.processing.results", doc, "DocumentProcessingFailed",
                node().put("documentId", doc.toString()).put("versionNumber", 1).put("reason", "x"), t0.plusSeconds(10));
        publish("document.events", doc, "DocumentProcessingRequested", document(doc, 2), t0.plusSeconds(20));
        publish("document.events", gone, "DocumentUploaded", document(gone, 1), t0);
        publish("document.events", gone, "DocumentDeleted", node().put("documentId", gone.toString()), t0.plusSeconds(1));
        awaitRows("document_fact where current_version = 2", 1);
        awaitRows("document_fact where deleted", 1);

        overview(admin)
                .andExpect(jsonPath("$.documents.total").value(1))
                .andExpect(jsonPath("$.documents.byIndexingStatus.PENDING").value(1))
                .andExpect(jsonPath("$.documents.byIndexingStatus.FAILED").value(0))
                .andExpect(jsonPath("$.documents.byCategory[0].code").value("reglements"));

        publish("document.processing.results", doc, "DocumentIndexed",
                node().put("documentId", doc.toString()).put("versionNumber", 2), t0.plusSeconds(30));
        awaitRows("document_fact where indexing_status = 'INDEXED'", 1);
        overview(admin).andExpect(jsonPath("$.documents.byIndexingStatus.INDEXED").value(1));
    }

    @Test
    void assistantFiguresAreForAdministratorsOnly() throws Exception {
        Instant t0 = Instant.now();   // "today" in the per-day series
        UUID conversation = UUID.randomUUID();
        publish("assistant.events", conversation, "AssistantQuestionAnswered", answer("ANSWERED", 1000), t0);
        publish("assistant.events", conversation, "AssistantQuestionAnswered", answer("NO_CONTEXT", 3000), t0);
        awaitRows("assistant_answer", 2);

        overview(admin)
                .andExpect(jsonPath("$.assistant.questions").value(2))
                .andExpect(jsonPath("$.assistant.noContext").value(1))
                .andExpect(jsonPath("$.assistant.averageLatencyMs").value(2000))
                .andExpect(jsonPath("$.assistant.perDay[29].count").value(2));
    }

    @Test
    void aMalformedMessageDoesNotStopTheConsumer() throws Exception {
        kafka.send("request.events", "k", "not json").get();
        UUID a = UUID.randomUUID();
        publish("request.events", a, "RequestSubmitted", submitted(a, "info", "releve-notes"), Instant.now());
        awaitRows("request_fact", 1);
    }

    // ---- helpers -----------------------------------------------------------------------------

    private ResultActions overview(String token) throws Exception {
        return mvc.perform(get(URL).header("Authorization", "Bearer " + token));
    }

    private void awaitRows(String fromWhere, int expected) {
        await().atMost(Duration.ofSeconds(30)).until(
                () -> jdbc.queryForObject("select count(*) from " + fromWhere, Integer.class) == expected);
    }

    private UUID publish(String topic, UUID key, String type, ObjectNode payload, Instant occurredAt) throws Exception {
        UUID eventId = UUID.randomUUID();
        publish(topic, key, eventId, type, payload, occurredAt);
        return eventId;
    }

    private void publish(String topic, UUID key, UUID eventId, String type, ObjectNode payload, Instant occurredAt)
            throws Exception {
        ObjectNode envelope = node();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", type);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("producer", "test-service");
        envelope.put("correlationId", "req-1");
        envelope.set("payload", payload);
        kafka.send(topic, key.toString(), json.writeValueAsString(envelope)).get();
    }

    private ObjectNode node() {
        return json.createObjectNode();
    }

    private ObjectNode request(UUID id, String department, String type) {
        return node().put("requestId", id.toString()).put("reference", "DEM-2026-000001").put("typeCode", type)
                .put("typeLabel", "Type " + type).put("requesterId", UUID.randomUUID().toString())
                .put("departmentCode", department);
    }

    private ObjectNode submitted(UUID id, String department, String type) {
        return request(id, department, type).put("status", "SUBMITTED");
    }

    private ObjectNode changed(UUID id, String from, String to, Instant at) {
        return request(id, "info", "reclamation-note").put("fromStatus", from).put("toStatus", to)
                .put("changedAt", at.toString());
    }

    private ObjectNode user(UUID id, String type, String department) {
        return node().put("userId", id.toString()).put("userType", type).put("departmentCode", department);
    }

    private ObjectNode document(UUID id, int version) {
        return node().put("documentId", id.toString()).put("versionNumber", version).put("categoryCode", "reglements")
                .put("visibility", "PUBLIC").putNull("departmentCode");
    }

    private ObjectNode answer(String status, int latency) {
        return node().put("conversationId", UUID.randomUUID().toString())
                .put("answerMessageId", UUID.randomUUID().toString()).put("userId", UUID.randomUUID().toString())
                .put("answerStatus", status).put("latencyMs", latency).put("citationCount", 1);
    }
}
