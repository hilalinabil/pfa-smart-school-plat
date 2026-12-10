package com.pfaPrjt.services.audit.event;

import java.time.Clock;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.audit.repository.AuditRecordRepository;
import com.pfaPrjt.services.audit.web.RequestIdMdcFilter;

import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * Records every event of the audited topics. Idempotent: the eventId is unique, a redelivery is
 * skipped. Malformed messages go to {@code <topic>.audit-service.dlt}.
 */
@Component
public class AuditEventListener {

    private final JsonMapper jsonMapper;
    private final AuditRecordFactory factory;
    private final AuditRecordRepository records;
    private final MeterRegistry meters;
    private final Clock clock;

    public AuditEventListener(JsonMapper jsonMapper, AuditRecordFactory factory, AuditRecordRepository records,
            MeterRegistry meters, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.factory = factory;
        this.records = records;
        this.meters = meters;
        this.clock = clock;
    }

    @KafkaListener(groupId = "${spring.application.name}", topics = {Topics.IDENTITY_EVENTS, Topics.USER_EVENTS,
            Topics.DOCUMENT_EVENTS, Topics.REQUEST_EVENTS, Topics.ASSISTANT_EVENTS})
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        if (envelope.eventId() == null || envelope.eventType() == null || envelope.occurredAt() == null
                || envelope.payload() == null || !envelope.payload().isObject()) {
            throw new IllegalArgumentException("Incomplete envelope");
        }
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            if (records.existsByEventId(envelope.eventId())) {
                meters.counter("audit.events", "topic", record.topic(), "outcome", "duplicate").increment();
                return;
            }
            records.save(factory.create(record.topic(), record.key(), envelope, clock.instant()));
            meters.counter("audit.events", "topic", record.topic(), "outcome", "recorded").increment();
        }
    }
}
