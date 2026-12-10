package com.pfaPrjt.services.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

import tools.jackson.databind.node.ObjectNode;

/** Local user directory from user.events / identity.events, and the outbox reaching Kafka. */
class DirectoryAndEventsTests extends IntegrationTestSupport {

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private void publish(String topic, String key, String type, ObjectNode payload) throws Exception {
        ObjectNode e = json.createObjectNode();
        e.put("eventId", UUID.randomUUID().toString());
        e.put("eventType", type);
        e.put("eventVersion", 1);
        e.put("occurredAt", Instant.now().toString());
        e.put("producer", "test");
        e.set("payload", payload);
        kafka.send(topic, key, json.writeValueAsString(e)).get();
    }

    @Test
    void directoryFollowsProfilesAndAccountStatusInAnyOrder() throws Exception {
        UUID id = UUID.randomUUID();
        ObjectNode activated = json.createObjectNode();
        activated.put("userId", id.toString());
        publish("identity.events", id.toString(), "AccountActivated", activated);   // before the profile
        ObjectNode registered = json.createObjectNode();
        registered.put("userId", id.toString());
        registered.put("email", "nadia@univ.test");
        registered.put("firstName", "Nadia");
        registered.put("lastName", "Agent");
        registered.put("userType", "STAFF");
        registered.put("departmentCode", "scolarite");
        publish("user.events", id.toString(), "UserRegistered", registered);

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "select count(*) from user_directory where user_id = ? and email is not null and account_status = 'ACTIVE'",
                Integer.class, id) == 1);
        assertThat(jdbc.queryForObject("select department_code from user_directory where user_id = ?", String.class, id))
                .isEqualTo("scolarite");
    }

    @Test
    void outboxEventsArePublished() throws Exception {
        submitted(student, "attestation-scolarite");
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "select count(*) from outbox_event where published_at is null", Integer.class) == 0);
        String payload = jdbc.queryForObject("select payload from outbox_event", String.class);
        assertThat(payload).contains("\"eventType\":\"RequestSubmitted\"").contains("\"departmentCode\":\"scolarite\"")
                .contains("\"typeLabel\":\"Attestation de scolarité\"").contains("\"producer\":\"request-service\"");
    }
}
