package com.pfaPrjt.services.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import tools.jackson.databind.JsonNode;

/** README §7.4 steps 1-2: an administrator registers a user; UserRegistered is published. */
class UserRegistrationTests extends IntegrationTestSupport {

    @Test
    void administratorRegistersAStudentAndUserRegisteredIsPublished() throws Exception {
        JsonNode created = registerStudent("Amina.Student@Univ.test");

        assertThat(created.get("email").asString()).isEqualTo("amina.student@univ.test");
        assertThat(created.at("/department/code").asString()).isEqualTo("info");   // derived from the programme
        assertThat(created.at("/programme/code").asString()).isEqualTo("ing-info");
        assertThat(created.get("accountStatus").asString()).isEqualTo("PENDING_ACTIVATION");

        String envelope = jdbc.queryForObject(
                "select payload from outbox_event where event_type = 'UserRegistered'", String.class);
        JsonNode event = json.readTree(envelope);
        assertThat(event.get("producer").asString()).isEqualTo("user-service");
        assertThat(event.at("/payload/userId").asString()).isEqualTo(created.get("id").asString());
        assertThat(event.at("/payload/initialRoles/0/roleId").asString()).isEqualTo(ROLE_STUDENT.toString());
        assertThat(event.at("/payload/registeredBy").asString()).isEqualTo(adminId.toString());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                jdbc.queryForObject("select count(*) from outbox_event where published_at is null", Long.class))
                .isZero());
    }

    @Test
    void emailsAreUniqueIgnoringCase() throws Exception {
        registerStudent("twice@univ.test");
        mvc.perform(post("/api/v1/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(user("TWICE@univ.test", "TEACHER", Map.of("departmentCode", "info")))))
                .andExpect(status().isConflict());
    }

    @Test
    void organisationRulesAreEnforced() throws Exception {
        expectBadRequest(user("s1@univ.test", "STUDENT", Map.of()), "A student must belong to a programme.");
        expectBadRequest(user("s2@univ.test", "STUDENT", Map.of("programmeCode", "ing-info", "departmentCode", "math")),
                "The programme does not belong to this department.");
        expectBadRequest(user("t1@univ.test", "TEACHER", Map.of("programmeCode", "ing-info")),
                "Only students belong to a programme.");
        expectBadRequest(user("t2@univ.test", "TEACHER", Map.of("departmentCode", "nowhere")),
                "Unknown department: nowhere");
    }

    @Test
    void invalidInputIsReportedPerField() throws Exception {
        mvc.perform(post("/api/v1/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(user("not-an-email", "STAFF", Map.of("phone", "call me")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("email")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("phone")));
    }

    @Test
    void registrationRequiresTheUserCreatePermission() throws Exception {
        String body = toJson(user("x@univ.test", "STAFF", Map.of()));
        mvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        mvc.perform(post("/api/v1/users").header("Authorization", bearer(TestTokens.token(UUID.randomUUID(),
                        STUDENT_PERMISSIONS))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/users").header("Authorization", bearer(TestTokens.expiredToken(adminId,
                        ADMIN_PERMISSIONS))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/users").header("Authorization", bearer(TestTokens.tokenFromOtherIssuer(adminId,
                        ADMIN_PERMISSIONS))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        assertThat(outboxEventTypes()).isEmpty();
    }

    private void expectBadRequest(Map<String, Object> body, String message) throws Exception {
        mvc.perform(post("/api/v1/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(message));
    }

    private static Map<String, Object> user(String email, String type, Map<String, String> extra) {
        Map<String, Object> body = new HashMap<>(Map.of("email", email, "firstName", "Test", "lastName", "User",
                "userType", type, "initialRoles", List.of()));
        body.putAll(extra);
        return body;
    }
}
