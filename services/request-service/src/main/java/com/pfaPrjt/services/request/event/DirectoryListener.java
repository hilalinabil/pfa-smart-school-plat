package com.pfaPrjt.services.request.event;

import java.time.Clock;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.request.entity.DirectoryUser;
import com.pfaPrjt.services.request.entity.ProcessedEvent;
import com.pfaPrjt.services.request.repository.DirectoryUserRepository;
import com.pfaPrjt.services.request.repository.ProcessedEventRepository;
import com.pfaPrjt.services.request.web.RequestIdMdcFilter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the local user directory (README §5 "local data copies"): profiles from
 * {@code user.events}, account status from {@code identity.events}. Idempotent; malformed messages
 * go to {@code <topic>.request-service.dlt}.
 */
@Component
public class DirectoryListener {

    private final JsonMapper jsonMapper;
    private final DirectoryUserRepository users;
    private final ProcessedEventRepository processed;
    private final Clock clock;

    public DirectoryListener(JsonMapper jsonMapper, DirectoryUserRepository users, ProcessedEventRepository processed,
            Clock clock) {
        this.jsonMapper = jsonMapper;
        this.users = users;
        this.processed = processed;
        this.clock = clock;
    }

    @KafkaListener(topics = {Topics.USER_EVENTS, Topics.IDENTITY_EVENTS}, groupId = "${spring.application.name}")
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        if (envelope.eventId() == null || envelope.eventType() == null || envelope.payload() == null) {
            throw new IllegalArgumentException("Incomplete envelope");
        }
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            if (processed.existsById(envelope.eventId())) {
                return;
            }
            JsonNode p = envelope.payload();
            switch (envelope.eventType()) {
                case "UserRegistered", "UserProfileUpdated" -> user(p).updateProfile(text(p, "email"),
                        text(p, "firstName"), text(p, "lastName"), text(p, "userType"), optional(p, "departmentCode"),
                        clock.instant());
                case "AccountActivated" -> user(p).updateStatus("ACTIVE", clock.instant());
                case "AccountDeactivated" -> user(p).updateStatus("DEACTIVATED", clock.instant());
                case "AccountReactivated" -> user(p).updateStatus(text(p, "status"), clock.instant());
                default -> {
                    // not used by this service
                }
            }
            processed.save(new ProcessedEvent(envelope.eventId(), envelope.eventType(), clock.instant()));
        }
    }

    private DirectoryUser user(JsonNode p) {
        UUID id = UUID.fromString(text(p, "userId"));
        return users.findById(id).orElseGet(() -> users.save(new DirectoryUser(id, clock.instant())));
    }

    private static String text(JsonNode p, String field) {
        JsonNode v = p.get(field);
        if (v == null || v.isNull() || v.asString().isBlank()) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return v.asString();
    }

    private static String optional(JsonNode p, String field) {
        JsonNode v = p.get(field);
        return v == null || v.isNull() || v.asString().isBlank() ? null : v.asString();
    }
}
