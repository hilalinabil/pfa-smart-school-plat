package com.pfaPrjt.services.notification.event;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** Strict reads of envelope payload fields: a missing field makes the message unprocessable. */
final class Payloads {

    private Payloads() {
    }

    static String text(JsonNode payload, String field) {
        JsonNode value = payload.get(field);
        if (value == null || value.isNull() || value.asString().isBlank()) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return value.asString();
    }

    static String optionalText(JsonNode payload, String field) {
        JsonNode value = payload.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    static UUID uuid(JsonNode payload, String field) {
        return UUID.fromString(text(payload, field));
    }

    static int integer(JsonNode payload, String field) {
        JsonNode value = payload.get(field);
        if (value == null || !value.canConvertToInt()) {
            throw new IllegalArgumentException("Missing payload field " + field);
        }
        return value.asInt();
    }
}
