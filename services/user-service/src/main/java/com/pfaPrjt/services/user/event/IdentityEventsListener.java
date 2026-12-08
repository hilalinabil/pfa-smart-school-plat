package com.pfaPrjt.services.user.event;

import java.time.Clock;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.user.entity.AccountStatus;
import com.pfaPrjt.services.user.entity.ProcessedEvent;
import com.pfaPrjt.services.user.repository.ProcessedEventRepository;
import com.pfaPrjt.services.user.service.UserDirectoryService;
import com.pfaPrjt.services.user.web.RequestIdMdcFilter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the local copy of the account status up to date from identity.events, so the
 * directory can show it without calling the Identity &amp; Access Service. Idempotent; failures
 * are retried, then sent to {@link Topics#IDENTITY_EVENTS_DLT}.
 */
@Component
public class IdentityEventsListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityEventsListener.class);

    private final JsonMapper jsonMapper;
    private final ProcessedEventRepository processedEvents;
    private final UserDirectoryService directory;
    private final Clock clock;

    public IdentityEventsListener(JsonMapper jsonMapper, ProcessedEventRepository processedEvents,
            UserDirectoryService directory, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.processedEvents = processedEvents;
        this.directory = directory;
        this.clock = clock;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "${spring.application.name}")
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            if (processedEvents.existsById(envelope.eventId())) {
                return;
            }
            AccountStatus status = switch (envelope.eventType()) {
                case "AccountCreated" -> AccountStatus.PENDING_ACTIVATION;
                case "AccountActivated" -> AccountStatus.ACTIVE;
                case "AccountDeactivated" -> AccountStatus.DEACTIVATED;
                case "AccountReactivated" -> AccountStatus.valueOf(text(envelope.payload(), "status"));
                default -> null;
            };
            if (status != null) {
                UUID userId = UUID.fromString(text(envelope.payload(), "userId"));
                directory.applyAccountStatus(userId, status);
            } else {
                log.trace("Event type {} not used by this service; skipped", envelope.eventType());
            }
            processedEvents.save(new ProcessedEvent(envelope.eventId(), envelope.eventType(), clock.instant()));
        }
    }

    private static String text(JsonNode payload, String field) {
        JsonNode value = payload.get(field);
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return value.asString();
    }
}
