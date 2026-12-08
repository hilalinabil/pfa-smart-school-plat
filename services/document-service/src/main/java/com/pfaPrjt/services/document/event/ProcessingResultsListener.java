package com.pfaPrjt.services.document.event;

import java.time.Clock;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.document.entity.ProcessedEvent;
import com.pfaPrjt.services.document.repository.ProcessedEventRepository;
import com.pfaPrjt.services.document.service.DocumentService;
import com.pfaPrjt.services.document.web.RequestIdMdcFilter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * README §7.1 step 10: updates the indexing status from the Ingestion Worker's results
 * (contracts/events/document.processing.results.md). Idempotent; failures are retried, then
 * sent to {@link Topics#PROCESSING_RESULTS_DLT}.
 */
@Component
public class ProcessingResultsListener {

    private static final Logger log = LoggerFactory.getLogger(ProcessingResultsListener.class);

    private final JsonMapper jsonMapper;
    private final ProcessedEventRepository processedEvents;
    private final DocumentService documents;
    private final Clock clock;

    public ProcessingResultsListener(JsonMapper jsonMapper, ProcessedEventRepository processedEvents,
            DocumentService documents, Clock clock) {
        this.jsonMapper = jsonMapper;
        this.processedEvents = processedEvents;
        this.documents = documents;
        this.clock = clock;
    }

    @KafkaListener(topics = Topics.PROCESSING_RESULTS, groupId = "${spring.application.name}")
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope envelope = jsonMapper.readValue(record.value(), EventEnvelope.class);
        try (MDC.MDCCloseable ignored = envelope.correlationId() != null
                ? MDC.putCloseable(RequestIdMdcFilter.MDC_KEY, envelope.correlationId()) : null) {
            if (processedEvents.existsById(envelope.eventId())) {
                return;
            }
            switch (envelope.eventType()) {
                case "DocumentIndexed" -> documents.applyIndexingResult(documentId(envelope.payload()),
                        version(envelope.payload()), true, null);
                case "DocumentProcessingFailed" -> documents.applyIndexingResult(documentId(envelope.payload()),
                        version(envelope.payload()), false, text(envelope.payload(), "reason"));
                default -> log.trace("Event type {} not used by this service; skipped", envelope.eventType());
            }
            processedEvents.save(new ProcessedEvent(envelope.eventId(), envelope.eventType(), clock.instant()));
        }
    }

    private static UUID documentId(JsonNode payload) {
        return UUID.fromString(text(payload, "documentId"));
    }

    private static int version(JsonNode payload) {
        JsonNode value = payload.get("versionNumber");
        if (value == null || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Missing payload field versionNumber");
        }
        return value.asInt();
    }

    private static String text(JsonNode payload, String field) {
        JsonNode value = payload.get(field);
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return value.asString();
    }
}
