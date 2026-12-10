package com.pfaPrjt.services.reporting.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Which statistics the caller may read: everything ({@code report:read:all}), or only the
 * figures of the departments of their scoped role assignments ({@code report:read:department},
 * token claim {@code scopes.department}).
 */
public record CallerScope(boolean all, Set<String> departments) {

    public static final String READ_ALL = "report:read:all";
    public static final String READ_DEPARTMENT = "report:read:department";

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
