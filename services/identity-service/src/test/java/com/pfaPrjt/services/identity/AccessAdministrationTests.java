package com.pfaPrjt.services.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

/** README §7.5 and §8.1: dynamic roles, assignments, permission checks and safeguards. */
class AccessAdministrationTests extends IntegrationTestSupport {

    @Autowired
    private JwtDecoder jwtDecoder;

    private UUID adminId;
    private String admin;

    @BeforeEach
    void signInAdministrator() throws Exception {
        adminId = activeAccount("admin@univ.test", ROLE_ADMIN);
        admin = accessToken("admin@univ.test");
    }

    @Test
    void requestsWithoutTokenOrPermissionAreRejected() throws Exception {
        mvc.perform(get("/api/v1/access/roles"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        activeAccount("student@univ.test", ROLE_STUDENT);
        mvc.perform(get("/api/v1/access/roles").header("Authorization", bearer(accessToken("student@univ.test"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action."));

        mvc.perform(get("/api/v1/access/roles").header("Authorization", bearer("not-a-jwt")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void administratorCreatesRoleAndAssignsItWithDepartmentScope() throws Exception {
        String body = mvc.perform(post("/api/v1/access/roles").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", "Responsable de stages",
                                "permissions", List.of("request:read:department", "request:process")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.permissions[0]").value("request:process"))
                .andReturn().getResponse().getContentAsString();
        UUID roleId = UUID.fromString(json.readTree(body).get("id").asString());

        // Names are unique, case-insensitively.
        mvc.perform(post("/api/v1/access/roles").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", "responsable DE STAGES", "permissions", List.of()))))
                .andExpect(status().isConflict());

        UUID staffId = activeAccount("staff@univ.test");
        mvc.perform(post("/api/v1/access/accounts/{id}/roles", staffId).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("roleId", roleId.toString(), "departmentScope", "info"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope.type").value("department"))
                .andExpect(jsonPath("$.scope.value").value("info"));

        // The new role is in the staff member's next token, with its scope.
        var jwt = jwtDecoder.decode(accessToken("staff@univ.test"));
        assertThat(jwt.getClaimAsStringList("perms")).containsExactly("request:process", "request:read:department");
        assertThat(jwt.getClaimAsMap("scopes")).containsEntry("department", List.of("info"));

        // A role that is still assigned cannot be deleted.
        mvc.perform(delete("/api/v1/access/roles/{id}", roleId).header("Authorization", bearer(admin)))
                .andExpect(status().isConflict());

        assertThat(outboxEventTypes()).contains("RoleCreated", "RoleAssigned");
    }

    @Test
    void permissionsMustComeFromTheCatalogue() throws Exception {
        mvc.perform(post("/api/v1/access/roles").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", "Hacker", "permissions", List.of("everything:all")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("everything:all")));
    }

    @Test
    void changingRolePermissionsAppliesToTheNextTokenAndPublishesAnEvent() throws Exception {
        activeAccount("agent@univ.test", ROLE_AGENT);
        JsonNode agentRole = json.readTree(mvc.perform(get("/api/v1/access/roles/{id}", ROLE_AGENT)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        List<String> permissions = new java.util.ArrayList<>();
        agentRole.get("permissions").forEach(p -> permissions.add(p.asString()));
        permissions.add("document:upload");

        mvc.perform(put("/api/v1/access/roles/{id}", ROLE_AGENT).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", "Agent administratif", "permissions", permissions))))
                .andExpect(status().isOk());

        assertThat(jwtDecoder.decode(accessToken("agent@univ.test")).getClaimAsStringList("perms"))
                .contains("document:upload");
        String event = jdbc.queryForObject(
                "select payload from outbox_event where event_type = 'RolePermissionsChanged'", String.class);
        assertThat(json.readTree(event).at("/payload/added/0").asString()).isEqualTo("document:upload");

        // Restore the seed data for the other tests.
        permissions.remove("document:upload");
        mvc.perform(put("/api/v1/access/roles/{id}", ROLE_AGENT).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", "Agent administratif", "permissions", permissions))))
                .andExpect(status().isOk());
    }

    @Test
    void theLastAdministratorCannotBeLockedOut() throws Exception {
        UUID adminAssignment = jdbc.queryForObject("select id from role_assignment where account_id = ?",
                UUID.class, adminId);

        mvc.perform(delete("/api/v1/access/accounts/{id}/roles/{assignment}", adminId, adminAssignment)
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("role:manage")));

        mvc.perform(post("/api/v1/access/accounts/{id}/deactivate", adminId).header("Authorization", bearer(admin)))
                .andExpect(status().isConflict());

        mvc.perform(put("/api/v1/access/roles/{id}", ROLE_ADMIN).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("name", "Administrateur", "permissions", List.of("role:read")))))
                .andExpect(status().isConflict());

        // Nothing was changed.
        assertThat(jdbc.queryForObject("select status from account where id = ?", String.class, adminId))
                .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from role_permission where role_id = ?", Long.class,
                ROLE_ADMIN)).isGreaterThan(1);

        // With a second administrator, the first one can be deactivated.
        activeAccount("admin2@univ.test", ROLE_ADMIN);
        mvc.perform(post("/api/v1/access/accounts/{id}/deactivate", adminId).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));
    }

    @Test
    void deactivationBlocksSignInAndRevokesSessions() throws Exception {
        UUID studentId = activeAccount("leaving@univ.test", ROLE_STUDENT);
        String refreshToken = login("leaving@univ.test", PASSWORD).get("refreshToken").asString();

        mvc.perform(post("/api/v1/access/accounts/{id}/deactivate", studentId).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "leaving@univ.test", "password", PASSWORD))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/access/accounts/{id}/reactivate", studentId).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        login("leaving@univ.test", PASSWORD);

        assertThat(outboxEventTypes()).contains("AccountDeactivated", "AccountReactivated");
    }
}
