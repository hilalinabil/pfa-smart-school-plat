package com.pfaPrjt.services.audit.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** Response bodies of /api/v1/audit (contracts/openapi/audit-service.yaml). */
public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditEntry(UUID id, UUID eventId, String eventType, int eventVersion, String sourceTopic,
            String producer, UUID actorId, String subjectType, String subjectId, String departmentCode,
            String correlationId, Instant occurredAt, Instant recordedAt, JsonNode details) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    /** Search filters; all optional and combined with AND. */
    public record AuditQuery(UUID actorId, String subjectId, String eventType, String departmentCode, Instant from,
            Instant to) {
    }
}
