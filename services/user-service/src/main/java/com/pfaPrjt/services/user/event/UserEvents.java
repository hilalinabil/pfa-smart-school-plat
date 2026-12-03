package com.pfaPrjt.services.user.event;

import java.util.List;
import java.util.UUID;

/** Payloads published on user.events (version 1). Schemas: contracts/events/user.events.md. */
public final class UserEvents {

    public static final String USER_REGISTERED = "UserRegistered";
    public static final String USER_PROFILE_UPDATED = "UserProfileUpdated";

    private UserEvents() {
    }

    /** Role requested by the administrator; the Identity &amp; Access Service assigns it. */
    public record InitialRole(UUID roleId, String departmentScope) {
    }

    /** README §7.4 step 2. */
    public record UserRegistered(
            UUID userId,
            String email,
            String firstName,
            String lastName,
            String userType,
            String departmentCode,
            String programmeCode,
            List<InitialRole> initialRoles,
            UUID registeredBy) {
    }

    /** Full snapshot after the change, so consumers can refresh their local copies. */
    public record UserProfileUpdated(
            UUID userId,
            String email,
            String firstName,
            String lastName,
            String userType,
            String departmentCode,
            String programmeCode,
            String staffUnit,
            List<String> changedFields,
            UUID updatedBy) {
    }
}
