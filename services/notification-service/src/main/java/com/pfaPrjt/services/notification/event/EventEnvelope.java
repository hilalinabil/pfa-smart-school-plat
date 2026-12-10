package com.pfaPrjt.services.notification.event;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import tools.jackson.databind.JsonNode;

/**
 * Common envelope of every Kafka event (README §5 "Event contracts", contracts/events/).
 * Consumers deduplicate on {@code eventId} and dispatch on {@code eventType} + {@code eventVersion}.
 *
 * <p>Tolerant reader: unknown fields are ignored, so producers can add fields without
 * breaking consumers.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope(
        UUID eventId,
        String eventType,
        int eventVersion,
        Instant occurredAt,
        String producer,
        String correlationId,
        JsonNode payload) {
}
