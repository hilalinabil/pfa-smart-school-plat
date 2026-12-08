package com.pfaPrjt.services.document.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

import com.pfaPrjt.services.document.entity.Visibility;

/**
 * What the caller may do with documents, read from the access token (README §8.1):
 * {@code perms} (effective permissions) and {@code scopes.department} (departments of the
 * caller's scoped role assignments). Never role names.
 *
 * <p>Department rule: a token without any department scope means the caller's roles are not
 * limited to a department (e.g. the Administrateur role). A caller limited to departments
 * <em>reads</em> restricted documents of those departments and documents without a department,
 * but only <em>manages</em> (uploads, edits, deletes) documents of their own departments. Limitation: the token merges scopes over all roles, so a user with
 * one global and one scoped role is treated as scoped (see the Phase 4 branch notes).
 */
public record CallerAccess(UUID userId, Set<String> permissions, Set<String> departments) {

    public static final String READ_PUBLIC = "document:read:public";
    public static final String READ_RESTRICTED = "document:read:restricted";
    public static final String UPLOAD = "document:upload";
    public static final String UPDATE = "document:update";
    public static final String DELETE = "document:delete";
    public static final String MANAGE_ACCESS = "document:manage-access";

    public static CallerAccess from(Jwt jwt) {
        List<String> perms = jwt.getClaimAsStringList("perms");
        Set<String> departments = Set.of();
        Map<String, Object> scopes = jwt.getClaimAsMap("scopes");
        if (scopes != null && scopes.get("department") instanceof Collection<?> values) {
            departments = values.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        }
        return new CallerAccess(UUID.fromString(jwt.getSubject()),
                perms == null ? Set.of() : Set.copyOf(perms), departments);
    }

    public boolean has(String permission) {
        return permissions.contains(permission);
    }

    /** Reading: does the caller see documents of {@code departmentCode} (null = no department)? */
    public boolean coversDepartment(String departmentCode) {
        return departmentCode == null || departments.isEmpty() || departments.contains(departmentCode);
    }

    /** Managing: may the caller act on documents of {@code departmentCode} (null = no department)? */
    public boolean managesDepartment(String departmentCode) {
        return departments.isEmpty() || (departmentCode != null && departments.contains(departmentCode));
    }

    /** Can the caller see a document with these access rules? */
    public boolean canRead(Visibility visibility, String departmentCode) {
        return switch (visibility) {
            case PUBLIC -> has(READ_PUBLIC) || has(READ_RESTRICTED);
            case RESTRICTED -> has(READ_RESTRICTED) && coversDepartment(departmentCode);
        };
    }

    /** Can the caller perform {@code permission} on a document of this department? */
    public boolean can(String permission, String departmentCode) {
        return has(permission) && managesDepartment(departmentCode);
    }

    /** True when the caller only sees department-bound documents of their own departments. */
    public boolean limitedToDepartments() {
        return !departments.isEmpty();
    }
}
