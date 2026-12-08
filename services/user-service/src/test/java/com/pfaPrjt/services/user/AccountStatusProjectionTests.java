package com.pfaPrjt.services.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

import com.pfaPrjt.services.user.service.BootstrapAdministrator;

/** Local copy of the account status, kept up to date from identity.events. */
class AccountStatusProjectionTests extends IntegrationTestSupport {

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private BootstrapAdministrator bootstrapAdministrator;

    @Test
    void accountEventsUpdateTheStatusAndAMalformedMessageDoesNotBlockTheTopic() throws Exception {
        UUID userId = UUID.fromString(registerStudent("status@univ.test").get("id").asString());

        // Poison message on the same partition (same key): goes to the dead-letter topic.
        kafka.send("identity.events", userId.toString(), "{not json").get();
        send(UUID.randomUUID(), "AccountActivated", userId, Map.of("userId", userId.toString()));
        awaitStatus(userId, "ACTIVE");

        UUID deactivation = UUID.randomUUID();
        send(deactivation, "AccountDeactivated", userId, Map.of("userId", userId.toString()));
        awaitStatus(userId, "DEACTIVATED");

        // A redelivered event is applied once only: a later reactivation is not undone.
        send(UUID.randomUUID(), "AccountReactivated", userId, Map.of("userId", userId.toString(), "status", "ACTIVE"));
        awaitStatus(userId, "ACTIVE");
        send(deactivation, "AccountDeactivated", userId, Map.of("userId", userId.toString()));
        UUID marker = UUID.randomUUID();
        send(marker, "RoleAssigned", userId, Map.of("userId", userId.toString()));
        await().atMost(Duration.ofSeconds(30)).until(() -> jdbc.queryForObject(
                "select count(*) from processed_event where event_id = ?", Long.class, marker) == 1);
        assertThat(status(userId)).isEqualTo("ACTIVE");
    }

    @Test
    void theFirstAdministratorIsRegisteredOnce() throws Exception {
        bootstrapAdministrator.run(null);
        bootstrapAdministrator.run(null);

        assertThat(jdbc.queryForObject("select count(*) from user_profile where email = 'bootstrap.admin@univ.test'",
                Long.class)).isEqualTo(1);
        String envelope = jdbc.queryForObject(
                "select payload from outbox_event where event_type = 'UserRegistered'", String.class);
        assertThat(json.readTree(envelope).at("/payload/initialRoles/0/roleId").asString())
                .isEqualTo("a0000000-0000-4000-8000-000000000004");
    }

    private void send(UUID eventId, String type, UUID userId, Map<String, String> payload) throws Exception {
        kafka.send("identity.events", userId.toString(), toJson(Map.of(
                "eventId", eventId.toString(),
                "eventType", type,
                "eventVersion", 1,
                "occurredAt", Instant.now().toString(),
                "producer", "identity-service",
                "payload", payload))).get();
    }

    private void awaitStatus(UUID userId, String expected) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(status(userId)).isEqualTo(expected));
    }

    private String status(UUID userId) {
        return jdbc.queryForObject("select account_status from user_profile where id = ?", String.class, userId);
    }
}
