package com.pfaPrjt.services.identity.event;

import java.time.Clock;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.identity.entity.ProcessedEvent;
import com.pfaPrjt.services.identity.repository.ProcessedEventRepository;
import com.pfaPrjt.services.identity.service.AccountProvisioningService;
import com.pfaPrjt.services.identity.web.RequestIdMdcFilter;

import tools.jackson.databind.json.JsonMapper;

/**
 * Consumes user.events. Idempotent: the event ID is recorded in the same transaction as the
 * change, so a redelivered event is skipped. Failures are retried, then sent to
 * {@link Topics#USER_EVENTS_DLT} (see KafkaConfig).
 */
@Component
public class UserEventsListener {

    static final String USER_REGISTERED = "UserRegistered";

    private static final Logger log = LoggerFactory.getLogger(UserEventsListener.class);

    private final JsonMapper jsonMapper;
    private final ProcessedEventRepository processedEvents;
    private final AccountProvisioningService provisioning;
    private final Clock clock;

    public UserEventsListener(JsonMapper jsonMapper, ProcessedEventRepository processedEvents,
            AccountProvisioningService provisioning, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.processedEvents = processedEvents;
        this.provisioning = provisioning;
        this.clock = clock;
    }

    @KafkaListener(topics = Topics.USER_EVENTS, groupId = "${spring.application.name}")
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            if (processedEvents.existsById(envelope.eventId())) {
                log.debug("Event {} already processed; skipped", envelope.eventId());
                return;
            }
            switch (envelope.eventType()) {
                case USER_REGISTERED -> provisioning.provision(
                        jsonMapper.treeToValue(envelope.payload(), AccountProvisioningService.UserRegistered.class));
                default -> log.debug("Event type {} not used by this service; skipped", envelope.eventType());
            }
            processedEvents.save(new ProcessedEvent(envelope.eventId(), envelope.eventType(), clock.instant()));
        }
    }
}
