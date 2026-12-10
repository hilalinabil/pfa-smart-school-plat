package com.pfaPrjt.services.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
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

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class})
class AuditServiceTests {

    private static final String URL = "/api/v1/audit/events";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private final UUID adminId = UUID.randomUUID();
    private String auditor;

    @BeforeEach
    void clean() {
        // The table refuses deletes; only the test (database owner) may switch the guard off.
        jdbc.execute("alter table audit_log disable trigger user");
        jdbc.execute("truncate audit_log");
        jdbc.execute("alter table audit_log enable trigger user");
        auditor = TestTokens.token(adminId, "audit:read:all");
    }

    private UUID publish(String topic, String key, String type, ObjectNode payload, Instant occurredAt)
            throws Exception {
        UUID eventId = UUID.randomUUID();
        publish(topic, key, eventId, type, payload, occurredAt);
        return eventId;
    }

    private void publish(String topic, String key, UUID eventId, String type, ObjectNode payload, Instant occurredAt)
            throws Exception {
        ObjectNode envelope = json.createObjectNode();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", type);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("producer", "test-service");
        envelope.put("correlationId", "req-1");
        envelope.set("payload", payload);
        kafka.send(topic, key, json.writeValueAsString(envelope)).get();
    }

    private int rows() {
        return jdbc.queryForObject("select count(*) from audit_log", Integer.class);
    }

    private ObjectNode roleAssigned(UUID userId, String department, UUID by) {
        ObjectNode p = json.createObjectNode();
        p.put("userId", userId.toString());
        p.put("roleName", "Responsable pédagogique");
        if (department == null) {
            p.putNull("scope");
        } else {
            p.putObject("scope").put("type", "department").put("value", department);
        }
        p.put("assignedBy", by.toString());
        return p;
    }

    @Test
    void eventsAreRecordedWithActorSubjectAndDepartmentWithoutSecrets() throws Exception {
        UUID userId = UUID.randomUUID();
        ObjectNode p = roleAssigned(userId, "INFO", adminId);
        p.putObject("extra").put("activationLink", "http://x/activate?token=s3cret").put("note", "kept");
        UUID eventId = publish("identity.events", userId.toString(), "RoleAssigned", p, Instant.now());

        await().atMost(Duration.ofSeconds(20)).until(() -> rows() == 1);
        mvc.perform(get(URL).header("Authorization", "Bearer " + auditor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.content[0].actorId").value(adminId.toString()))
                .andExpect(jsonPath("$.content[0].subjectType").value("USER"))
                .andExpect(jsonPath("$.content[0].subjectId").value(userId.toString()))
                .andExpect(jsonPath("$.content[0].departmentCode").value("INFO"))
                .andExpect(jsonPath("$.content[0].details.extra.note").value("kept"))
                .andExpect(jsonPath("$.content[0].details.extra.activationLink").doesNotExist());
        assertThat(jdbc.queryForObject("select details::text from audit_log", String.class)).doesNotContain("s3cret");
    }

    @Test
    void aRedeliveredEventIsRecordedOnce() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        publish("identity.events", userId.toString(), eventId, "RoleAssigned", roleAssigned(userId, null, adminId),
                Instant.now());
        publish("identity.events", userId.toString(), eventId, "RoleAssigned", roleAssigned(userId, null, adminId),
                Instant.now());
        ObjectNode q = json.createObjectNode();
        q.put("userId", userId.toString());
        UUID conversation = UUID.randomUUID();
        publish("assistant.events", conversation.toString(), "AssistantQuestionAnswered", q, Instant.now());

        await().atMost(Duration.ofSeconds(20)).until(() -> rows() == 2);
        // The person who asked is the actor; the conversation is the subject.
        assertThat(jdbc.queryForObject("select actor_id::text || ' ' || subject_type from audit_log"
                + " where event_type = 'AssistantQuestionAnswered'", String.class))
                .isEqualTo(userId + " CONVERSATION");
    }

    @Test
    void theLogCannotBeChangedOrDeleted() throws Exception {
        UUID userId = UUID.randomUUID();
        publish("identity.events", userId.toString(), "RoleAssigned", roleAssigned(userId, null, adminId),
                Instant.now());
        await().atMost(Duration.ofSeconds(20)).until(() -> rows() == 1);

        assertThatThrownBy(() -> jdbc.update("update audit_log set actor_id = null"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from audit_log")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.execute("truncate audit_log")).hasMessageContaining("append-only");
        assertThat(rows()).isEqualTo(1);
    }

    @Test
    void departmentReadersSeeOnlyTheirDepartmentsAndFiltersCombine() throws Exception {
        Instant t0 = Instant.parse("2026-12-01T10:00:00Z");
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID otherAdmin = UUID.randomUUID();
        publish("identity.events", u1.toString(), "RoleAssigned", roleAssigned(u1, "INFO", adminId), t0);
        publish("identity.events", u2.toString(), "RoleAssigned", roleAssigned(u2, "MATH", otherAdmin),
                t0.plusSeconds(60));
        ObjectNode deleted = json.createObjectNode();   // no department: only for audit:read:all
        UUID doc = UUID.randomUUID();
        deleted.put("documentId", doc.toString());
        deleted.put("deletedBy", adminId.toString());
        UUID deletedEvent = publish("document.events", doc.toString(), "DocumentDeleted", deleted,
                t0.plusSeconds(120));
        await().atMost(Duration.ofSeconds(20)).until(() -> rows() == 3);

        mvc.perform(get(URL).header("Authorization", "Bearer " + auditor))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].eventType").value("DocumentDeleted"));   // newest first
        mvc.perform(get(URL + "?actorId=" + adminId + "&from=2026-12-01T10:00:30Z")
                .header("Authorization", "Bearer " + auditor))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].subjectType").value("DOCUMENT"));

        String infoReader = TestTokens.scopedToken(UUID.randomUUID(), List.of("INFO"), "audit:read:department");
        mvc.perform(get(URL).header("Authorization", "Bearer " + infoReader))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].departmentCode").value("INFO"));
        mvc.perform(get(URL + "?departmentCode=MATH").header("Authorization", "Bearer " + infoReader))
                .andExpect(jsonPath("$.totalElements").value(0));
        String id = jdbc.queryForObject("select id::text from audit_log where event_id = ?", String.class,
                deletedEvent);
        mvc.perform(get(URL + "/" + id).header("Authorization", "Bearer " + infoReader))
                .andExpect(status().isNotFound());
        mvc.perform(get(URL + "/" + id).header("Authorization", "Bearer " + auditor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.actorId").value(adminId.toString()));

        String unscoped = TestTokens.token(UUID.randomUUID(), "audit:read:department");
        mvc.perform(get(URL).header("Authorization", "Bearer " + unscoped))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void accessNeedsAnAuditPermission() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", "Bearer " + TestTokens.token(adminId, "document:read:public")))
                .andExpect(status().isForbidden());
        mvc.perform(get(URL + "?from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z")
                .header("Authorization", "Bearer " + auditor)).andExpect(status().isBadRequest());
        mvc.perform(get(URL + "?size=500").header("Authorization", "Bearer " + auditor))
                .andExpect(status().isBadRequest());
    }

    @Test
    void malformedMessagesDoNotBlockTheTopic() throws Exception {
        kafka.send("user.events", "k", "{not json").get();
        ObjectNode registered = json.createObjectNode();
        UUID userId = UUID.randomUUID();
        registered.put("userId", userId.toString());
        registered.put("departmentCode", "INFO");
        registered.putNull("registeredBy");
        publish("user.events", userId.toString(), "UserRegistered", registered, Instant.now());
        await().atMost(Duration.ofSeconds(20)).until(() -> rows() == 1);
        assertThat(jdbc.queryForObject("select actor_id is null and department_code = 'INFO' from audit_log",
                Boolean.class)).isTrue();
    }
}
