package com.pfaPrjt.services.identity.dto;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Requests and responses of {@code /api/v1/access/**}. */
public final class AccessDtos {

    /** Department codes, as defined by the User Profile Service (e.g. "scolarite", "info"). */
    public static final String SCOPE_VALUE_PATTERN = "^[a-z0-9][a-z0-9_-]{0,99}$";

    private AccessDtos() {
    }

    public record PermissionResponse(String code, String owningService, String description) {
    }

    public record RoleRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String description,
            @NotNull Set<@NotBlank String> permissions) {
    }

    public record RoleResponse(
            UUID id,
            String name,
            String description,
            List<String> permissions,
            Instant createdAt,
            Instant updatedAt) {
    }

    /** {@code departmentScope}: limits the role to one department; omitted for a global assignment. */
    public record AssignmentRequest(
            @NotNull UUID roleId,
            @Pattern(regexp = SCOPE_VALUE_PATTERN, message = "must be a department code") String departmentScope) {
    }

    public record ScopeResponse(String type, String value) {
    }

    public record AssignmentResponse(
            UUID id,
            UUID roleId,
            String roleName,
            ScopeResponse scope,
            Instant assignedAt,
            UUID assignedBy) {
    }

    public record AccountResponse(
            UUID userId,
            String email,
            String status,
            Instant createdAt,
            Instant activatedAt,
            Instant deactivatedAt,
            List<AssignmentResponse> assignments) {
    }
}
