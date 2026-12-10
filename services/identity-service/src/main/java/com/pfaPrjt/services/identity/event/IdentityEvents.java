package com.pfaPrjt.services.identity.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Payloads published on identity.events and notification.commands (version 1).
 * Schemas: contracts/events/identity.events.md.
 */
public final class IdentityEvents {

    public static final String ACCOUNT_CREATED = "AccountCreated";
    public static final String ACCOUNT_ACTIVATED = "AccountActivated";
    public static final String ACCOUNT_DEACTIVATED = "AccountDeactivated";
    public static final String ACCOUNT_REACTIVATED = "AccountReactivated";
    public static final String ROLE_ASSIGNED = "RoleAssigned";
    public static final String ROLE_REVOKED = "RoleRevoked";
    public static final String ROLE_CREATED = "RoleCreated";
    public static final String ROLE_PERMISSIONS_CHANGED = "RolePermissionsChanged";
    public static final String ROLE_DELETED = "RoleDeleted";
    public static final String PASSWORD_CHANGED = "PasswordChanged";
    public static final String NOTIFICATION_REQUESTED = "NotificationRequested";

    private IdentityEvents() {
    }

    public record Scope(String type, String value) {
    }

    public record AccountCreated(UUID userId, String email, String status) {
    }

    public record AccountActivated(UUID userId, Instant activatedAt) {
    }

    /** @param method {@code CHANGE} (signed in, knew the current password) or {@code RESET} (emailed link) */
    public record PasswordChanged(UUID userId, String method, Instant changedAt) {
    }

    public record AccountDeactivated(UUID userId, UUID deactivatedBy, Instant deactivatedAt) {
    }

    public record AccountReactivated(UUID userId, String status, UUID reactivatedBy) {
    }

    /** @param initial true for the roles requested in UserRegistered (given at account creation) */
    public record RoleAssigned(UUID userId, UUID assignmentId, UUID roleId, String roleName, Scope scope,
            UUID assignedBy, boolean initial) {
    }

    public record RoleRevoked(UUID userId, UUID assignmentId, UUID roleId, String roleName, Scope scope,
            UUID revokedBy) {
    }

    public record RoleCreated(UUID roleId, String name, List<String> permissions, UUID createdBy) {
    }

    public record RolePermissionsChanged(UUID roleId, String name, List<String> permissions,
            List<String> added, List<String> removed, UUID changedBy) {
    }

    public record RoleDeleted(UUID roleId, String name, UUID deletedBy) {
    }

    /** Command for the Notification Service. {@code parameters} depend on the template. */
    public record NotificationRequested(UUID recipientUserId, String recipientEmail, String channel,
            String template, java.util.Map<String, String> parameters) {
    }
}
