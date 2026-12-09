package com.pfaPrjt.services.assistant.event;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.assistant.entity.OutboxEvent;
import com.pfaPrjt.services.assistant.repository.OutboxEventRepository;
import com.pfaPrjt.services.assistant.web.RequestIdMdcFilter;

import tools.jackson.databind.json.JsonMapper;

/**
 * Records an event in the outbox table, inside the caller's transaction: the event exists
 * if and only if the change it describes was committed. {@link OutboxPublisher} sends it.
 */
@Component
public class OutboxWriter {

    public static final String PRODUCER = "assistant-service";
    public static final int EVENT_VERSION = 1;

    private final OutboxEventRepository repository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OutboxWriter(OutboxEventRepository repository, JsonMapper jsonMapper, Clock clock) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String topic, Object key, String eventType, Object payload) {
        Instant now = clock.instant();
        UUID eventId = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope(
                eventId,
                eventType,
                EVENT_VERSION,
                now,
                PRODUCER,
                MDC.get(RequestIdMdcFilter.MDC_KEY),
                jsonMapper.valueToTree(payload));
        repository.save(new OutboxEvent(eventId, topic, key.toString(), eventType,
                jsonMapper.writeValueAsString(envelope), now));
    }
}
