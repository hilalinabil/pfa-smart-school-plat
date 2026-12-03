package com.pfaPrjt.services.identity.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import com.pfaPrjt.services.identity.entity.RoleAssignment;

/**
 * What a user may do, derived from their role assignments (README §8.1):
 * role names (display only), effective permissions (union over all roles) and scope values
 * per scope type (e.g. {@code department -> [scolarite]}). All lists are sorted.
 */
public record EffectiveAccess(List<String> roles, List<String> permissions, Map<String, List<String>> scopes) {

    public static EffectiveAccess of(Collection<RoleAssignment> assignments) {
        TreeSet<String> roles = new TreeSet<>();
        TreeSet<String> permissions = new TreeSet<>();
        Map<String, TreeSet<String>> scopes = new TreeMap<>();
        for (RoleAssignment assignment : assignments) {
            roles.add(assignment.getRole().getName());
            permissions.addAll(assignment.getRole().permissionCodes());
            if (assignment.getScopeType() != null) {
                scopes.computeIfAbsent(assignment.getScopeType(), type -> new TreeSet<>())
                        .add(assignment.getScopeValue());
            }
        }
        Map<String, List<String>> scopeLists = new TreeMap<>();
        scopes.forEach((type, values) -> scopeLists.put(type, List.copyOf(values)));
        return new EffectiveAccess(List.copyOf(roles), List.copyOf(permissions), scopeLists);
    }
}
