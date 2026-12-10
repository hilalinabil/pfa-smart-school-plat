package com.pfaPrjt.services.reporting.event;

import java.sql.Timestamp;
import java.time.Clock;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.reporting.web.RequestIdMdcFilter;

import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * Feeds the read models. Idempotent: an event ID is applied once (processed_event, same
 * transaction as the change). Malformed messages go to {@code <topic>.reporting-service.dlt}.
 */
@Component
public class ReportingEventListener {

    private final JsonMapper jsonMapper;
    private final ReadModelWriter writer;
    private final JdbcClient jdbc;
    private final MeterRegistry meters;
    private final Clock clock;

    public ReportingEventListener(JsonMapper jsonMapper, ReadModelWriter writer, JdbcClient jdbc,
            MeterRegistry meters, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.writer = writer;
        this.jdbc = jdbc;
        this.meters = meters;
        this.clock = clock;
    }

    @KafkaListener(groupId = "${spring.application.name}", topics = {Topics.IDENTITY_EVENTS, Topics.USER_EVENTS,
            Topics.DOCUMENT_EVENTS, Topics.DOCUMENT_RESULTS, Topics.REQUEST_EVENTS, Topics.ASSISTANT_EVENTS})
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        if (envelope.eventId() == null || envelope.eventType() == null || envelope.occurredAt() == null
                || envelope.payload() == null || !envelope.payload().isObject()) {
            throw new IllegalArgumentException("Incomplete envelope");
        }
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            int inserted = jdbc.sql("""
                    INSERT INTO processed_event (event_id, topic, processed_at) VALUES (:id, :topic, :at)
                    ON CONFLICT (event_id) DO NOTHING
                    """)
                    .param("id", envelope.eventId())
                    .param("topic", record.topic())
                    .param("at", Timestamp.from(clock.instant()))
                    .update();
            if (inserted == 0) {
                meters.counter("reporting.events", "topic", record.topic(), "outcome", "duplicate").increment();
                return;
            }
            writer.apply(record.topic(), envelope);
            meters.counter("reporting.events", "topic", record.topic(), "outcome", "applied").increment();
        }
    }
}
