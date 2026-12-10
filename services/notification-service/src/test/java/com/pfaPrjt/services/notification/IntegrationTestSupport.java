package com.pfaPrjt.services.notification;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Full application with real PostgreSQL and Kafka and a recording mail sender; data wiped before each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class, IntegrationTestSupport.Mail.class})
public abstract class IntegrationTestSupport {

    @TestConfiguration(proxyBeanMethods = false)
    static class Mail {
        @Bean
        MailCapture mailCapture() {
            return new MailCapture();
        }
    }

    protected static final String URL = "/api/v1/notifications";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    @Autowired
    protected KafkaTemplate<String, String> kafka;

    @Autowired
    protected MailCapture mail;

    protected final UUID aliceId = UUID.randomUUID();
    protected final UUID bobId = UUID.randomUUID();
    protected String alice;
    protected String bob;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("truncate notification, notification_preference, email_delivery, indexing_request, processed_event");
        mail.reset();
        alice = TestTokens.token(aliceId);
        bob = TestTokens.token(bobId);
    }

    /** Publishes an event in the platform envelope; returns its eventId. */
    protected UUID publish(String topic, String key, String eventType, ObjectNode payload) throws Exception {
        UUID eventId = UUID.randomUUID();
        publish(topic, key, eventId, eventType, payload);
        return eventId;
    }

    protected void publish(String topic, String key, UUID eventId, String eventType, ObjectNode payload)
            throws Exception {
        ObjectNode envelope = json.createObjectNode();
        envelope.put("eventId", eventId.toString());
        envelope.put("eventType", eventType);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString());
        envelope.put("producer", "test");
        envelope.put("correlationId", "req-" + eventId);
        envelope.set("payload", payload);
        kafka.send(topic, key, json.writeValueAsString(envelope)).get();
    }

    protected ObjectNode payload() {
        return json.createObjectNode();
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
