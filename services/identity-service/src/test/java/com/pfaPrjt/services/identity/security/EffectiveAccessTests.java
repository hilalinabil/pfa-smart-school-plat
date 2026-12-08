package com.pfaPrjt.services.identity.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.pfaPrjt.services.identity.entity.Permission;
import com.pfaPrjt.services.identity.entity.Role;
import com.pfaPrjt.services.identity.entity.RoleAssignment;

class EffectiveAccessTests {

    @Test
    void permissionsAreTheUnionOfAllRolesAndScopesAreGroupedByType() throws Exception {
        Role agent = new Role("Agent", null, Set.of(permission("request:process"), permission("assistant:use")),
                Instant.now());
        Role manager = new Role("Manager", null,
                Set.of(permission("request:read:department"), permission("request:process")), Instant.now());
        UUID user = UUID.randomUUID();

        EffectiveAccess access = EffectiveAccess.of(List.of(
                new RoleAssignment(user, agent, null, null, Instant.now()),
                new RoleAssignment(user, manager, "scolarite", null, Instant.now()),
                new RoleAssignment(user, manager, "info", null, Instant.now())));

        assertThat(access.roles()).containsExactly("Agent", "Manager");
        assertThat(access.permissions())
                .containsExactly("assistant:use", "request:process", "request:read:department");
        assertThat(access.scopes()).isEqualTo(Map.of("department", List.of("info", "scolarite")));
    }

    @Test
    void noAssignmentsMeansNoAccess() {
        EffectiveAccess access = EffectiveAccess.of(List.of());
        assertThat(access.permissions()).isEmpty();
        assertThat(access.scopes()).isEmpty();
    }

    private static Permission permission(String code) throws Exception {
        var constructor = Permission.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Permission permission = constructor.newInstance();
        Field field = Permission.class.getDeclaredField("code");
        field.setAccessible(true);
        field.set(permission, code);
        return permission;
    }
}
