package com.pfaPrjt.services.notification.event;

import java.time.Clock;
import java.util.function.Consumer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.pfaPrjt.services.notification.entity.ProcessedEvent;
import com.pfaPrjt.services.notification.repository.ProcessedEventRepository;
import com.pfaPrjt.services.notification.web.RequestIdMdcFilter;

import tools.jackson.databind.json.JsonMapper;

/**
 * Common part of every consumer: parse the envelope, put its correlation ID in the logs, skip
 * events already processed, run the handler, record the event, all in the caller's transaction
 * (idempotent consumer, README §5).
 */
@Component
public class EventDispatcher {

    private final JsonMapper jsonMapper;
    private final ProcessedEventRepository processedEvents;
    private final Clock clock;

    public EventDispatcher(JsonMapper jsonMapper, ProcessedEventRepository processedEvents, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.processedEvents = processedEvents;
        this.clock = clock;
    }

    public void dispatch(ConsumerRecord<String, String> record, Consumer<EventEnvelope> handler) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        if (envelope.eventId() == null || envelope.eventType() == null || envelope.payload() == null) {
            throw new IllegalArgumentException("Incomplete envelope");
        }
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            if (processedEvents.existsById(envelope.eventId())) {
                return;
            }
            handler.accept(envelope);
            processedEvents.save(new ProcessedEvent(envelope.eventId(), envelope.eventType(), clock.instant()));
        }
    }

    public JsonMapper jsonMapper() {
        return jsonMapper;
    }
}
