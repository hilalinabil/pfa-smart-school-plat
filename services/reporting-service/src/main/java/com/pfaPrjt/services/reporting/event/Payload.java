package com.pfaPrjt.services.reporting.event;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** Typed reads of event payload fields. A missing required field sends the message to the DLT. */
final class Payload {

    private final JsonNode node;

    Payload(JsonNode node) {
        this.node = node;
    }

    UUID requiredUuid(String field) {
        UUID value = uuid(field);
        if (value == null) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return value;
    }

    UUID uuid(String field) {
        String value = text(field);
        return value == null ? null : UUID.fromString(value);
    }

    String requiredText(String field) {
        String value = text(field);
        if (value == null) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return value;
    }

    String text(String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || value.asString().isBlank() ? null : value.asString();
    }

    Integer integer(String field) {
        JsonNode value = node.get(field);
        return value == null || !value.isNumber() ? null : value.asInt();
    }

    Instant instant(String field, Instant fallback) {
        String value = text(field);
        return value == null ? fallback : Instant.parse(value);
    }
}
