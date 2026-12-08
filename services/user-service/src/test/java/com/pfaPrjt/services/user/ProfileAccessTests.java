package com.pfaPrjt.services.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import tools.jackson.databind.JsonNode;

/** Ownership checks (README §8): ":own" permissions only reach the caller's own profile. */
class ProfileAccessTests extends IntegrationTestSupport {

    @Test
    void aStudentReadsOnlyTheirOwnProfile() throws Exception {
        UUID me = UUID.fromString(registerStudent("me@univ.test").get("id").asString());
        UUID other = UUID.fromString(registerStudent("other@univ.test").get("id").asString());
        String student = TestTokens.token(me, STUDENT_PERMISSIONS);

        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("me@univ.test"));
        mvc.perform(get("/api/v1/users/{id}", me).header("Authorization", bearer(student)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/users/{id}", other).header("Authorization", bearer(student)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users").header("Authorization", bearer(student)))
                .andExpect(status().isForbidden());
    }

    @Test
    void aStudentUpdatesOnlyTheirContactData() throws Exception {
        UUID me = UUID.fromString(registerStudent("phone@univ.test").get("id").asString());
        String student = TestTokens.token(me, STUDENT_PERMISSIONS);

        mvc.perform(patch("/api/v1/users/me").header("Authorization", bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        // lastName is not part of the self-service request and is ignored
                        .content(toJson(Map.of("phone", "+212 600 000 000", "lastName", "Hacked"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+212 600 000 000"))
                .andExpect(jsonPath("$.lastName").value("El Idrissi"));

        mvc.perform(put("/api/v1/users/{id}", me).header("Authorization", bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("firstName", "A", "lastName", "B", "userType", "STAFF"))))
                .andExpect(status().isForbidden());

        String event = jdbc.queryForObject(
                "select payload from outbox_event where event_type = 'UserProfileUpdated'", String.class);
        assertThat(json.readTree(event).at("/payload/changedFields").toString()).isEqualTo("[\"phone\"]");
    }

    @Test
    void administratorSearchesAndUpdatesTheDirectory() throws Exception {
        registerStudent("search.one@univ.test");
        JsonNode second = registerStudent("search.two@univ.test");

        mvc.perform(get("/api/v1/users").param("q", "SEARCH.TWO").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].email").value("search.two@univ.test"));
        mvc.perform(get("/api/v1/users").param("type", "STUDENT").param("department", "info")
                        .header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/v1/users").param("q", "%").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/users").param("size", "500").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/v1/users/{id}", second.get("id").asString()).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("firstName", "Amina", "lastName", "El Idrissi",
                                "userType", "STUDENT", "programmeCode", "master-data", "studentNumber", "S-2026-01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.programme.code").value("master-data"))
                .andExpect(jsonPath("$.studentNumber").value("S-2026-01"));
    }

    @Test
    void departmentsAreAvailableToEverySignedInUser() throws Exception {
        mvc.perform(get("/api/v1/users/departments")
                        .header("Authorization", bearer(TestTokens.token(UUID.randomUUID()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'info')].programmes[*].code").isNotEmpty());
    }

    @Test
    void unknownUserIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/users/{id}", UUID.randomUUID()).header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("User not found."));
    }
}
