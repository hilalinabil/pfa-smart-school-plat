package com.pfaPrjt.services.audit.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * What part of the audit log the caller may read: everything ({@code audit:read:all}), or the
 * entries of the departments of their scoped role assignments ({@code audit:read:department},
 * token claim {@code scopes.department}). Entries without a department are only visible with
 * {@code audit:read:all}.
 */
public record CallerScope(boolean all, Set<String> departments) {

    public static final String READ_ALL = "audit:read:all";
    public static final String READ_DEPARTMENT = "audit:read:department";

    public static CallerScope from(Jwt jwt) {
        List<String> perms = jwt.getClaimAsStringList("perms");
        boolean all = perms != null && perms.contains(READ_ALL);
        Set<String> departments = Set.of();
        Map<String, Object> scopes = jwt.getClaimAsMap("scopes");
        if (scopes != null && scopes.get("department") instanceof Collection<?> values) {
            departments = values.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        }
        return new CallerScope(all, departments);
    }
}
