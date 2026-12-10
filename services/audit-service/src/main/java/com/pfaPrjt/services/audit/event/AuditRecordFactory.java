package com.pfaPrjt.services.audit.event;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.pfaPrjt.services.audit.entity.AuditRecord;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns an event into an audit record: who did it (actor), on what (subject), in which
 * department, and the payload as details. Works for event types it does not know yet (tolerant):
 * the actor is the first field of {@link #ACTOR_FIELDS} present.
 */
@Component
public class AuditRecordFactory {

    /** Payload fields that name the user who acted, in order of preference. */
    static final List<String> ACTOR_FIELDS = List.of("registeredBy", "updatedBy", "assignedBy", "revokedBy", "addedBy",
            "createdBy", "changedBy", "deactivatedBy", "reactivatedBy", "uploadedBy", "deletedBy", "requestedBy",
            "submittedBy", "processedBy", "actorId");

    /** Events where the subject user is also the actor. */
    private static final Set<String> SELF_ACTIONS = Set.of("AccountActivated", "AssistantQuestionAnswered");

    /** Fields never written to the audit log, whatever the event (defence in depth). */
    private static final Set<String> SECRET_FIELDS = Set.of("password", "passwordhash", "token", "secret",
            "activationlink", "resetlink", "parameters", "accesstoken", "refreshtoken");

    public AuditRecord create(String topic, String key, EventEnvelope envelope, java.time.Instant now) {
        JsonNode payload = envelope.payload();
        return new AuditRecord(envelope.eventId(), envelope.eventType(), envelope.eventVersion(), topic,
                envelope.producer(), actor(envelope.eventType(), payload), subjectType(topic, envelope.eventType()),
                key, department(payload), envelope.correlationId(), envelope.occurredAt(), now,
                sanitize(payload).toString());
    }

    private static UUID actor(String eventType, JsonNode payload) {
        for (String field : ACTOR_FIELDS) {
            UUID id = uuid(payload.get(field));
            if (id != null) {
                return id;
            }
        }
        return SELF_ACTIONS.contains(eventType) ? uuid(payload.get("userId")) : null;
    }

    private static String subjectType(String topic, String eventType) {
        if (Topics.IDENTITY_EVENTS.equals(topic)) {
            return eventType.startsWith("Role") && !eventType.equals("RoleAssigned")
                    && !eventType.equals("RoleRevoked") ? "ROLE" : "USER";
        }
        return Topics.SUBJECT_TYPES.getOrDefault(topic, "OTHER");
    }

    /** {@code departmentCode}, or the department scope of a role assignment. */
    private static String department(JsonNode payload) {
        JsonNode code = payload.get("departmentCode");
        if (code != null && code.isString() && !code.asString().isBlank()) {
            return code.asString();
        }
        JsonNode scope = payload.get("scope");
        if (scope != null && scope.isObject() && "department".equals(scope.path("type").asString(null))) {
            String value = scope.path("value").asString(null);
            return value == null || value.isBlank() ? null : value;
        }
        return null;
    }

    private static JsonNode sanitize(JsonNode node) {
        if (node instanceof ObjectNode object) {
            ObjectNode copy = object.deepCopy();
            removeSecrets(copy);
            return copy;
        }
        return node;
    }

    private static void removeSecrets(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.propertyNames().stream().toList().forEach(name -> {
                if (SECRET_FIELDS.contains(name.toLowerCase(Locale.ROOT))) {
                    object.remove(name);
                } else {
                    removeSecrets(object.get(name));
                }
            });
        } else if (node != null && node.isArray()) {
            node.forEach(AuditRecordFactory::removeSecrets);
        }
    }

    private static UUID uuid(JsonNode value) {
        if (value == null || !value.isString()) {
            return null;
        }
        try {
            return UUID.fromString(value.asString());
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
    }
}
