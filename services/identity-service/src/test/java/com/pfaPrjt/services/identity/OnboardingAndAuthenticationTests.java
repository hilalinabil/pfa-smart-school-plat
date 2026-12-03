package com.pfaPrjt.services.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import tools.jackson.databind.JsonNode;

/** README §7.4: UserRegistered -> pending account -> activation link -> sign-in -> refresh -> sign-out. */
class OnboardingAndAuthenticationTests extends IntegrationTestSupport {

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void userRegisteredCreatesPendingAccountThatActivatesAndSignsIn() throws Exception {
        UUID userId = UUID.randomUUID();
        String email = "amina.student@univ.test";
        UUID eventId = publishUserRegistered(userId, email,
                List.of(Map.of("roleId", ROLE_STUDENT.toString())));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                jdbc.queryForObject("select status from account where id = ?", String.class, userId))
                .isEqualTo("PENDING_ACTIVATION"));

        // Redelivery of the same event is ignored (idempotent consumer).
        kafka.send("user.events", userId.toString(), userRegisteredEnvelope(eventId, userId, email,
                List.of(Map.of("roleId", ROLE_STUDENT.toString())))).get();

        // No password yet: sign-in fails like an unknown account.
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));

        String activationToken = activationTokenFromOutbox(userId);
        mvc.perform(post("/api/v1/auth/activate").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("token", activationToken, "password", PASSWORD))))
                .andExpect(status().isNoContent());

        // The link is single-use.
        mvc.perform(post("/api/v1/auth/activate").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("token", activationToken, "password", PASSWORD))))
                .andExpect(status().isBadRequest());

        JsonNode tokens = login(email, PASSWORD);
        Jwt jwt = jwtDecoder.decode(tokens.get("accessToken").asString());
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("Étudiant");
        assertThat(jwt.getClaimAsStringList("perms")).contains("request:create", "assistant:use")
                .doesNotContain("role:manage");
        assertThat(tokens.get("expiresIn").asLong()).isEqualTo(900);

        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(tokens.get("accessToken").asString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.roles", contains("Étudiant")));

        // Exactly one account and one assignment despite the duplicate event.
        assertThat(jdbc.queryForObject("select count(*) from role_assignment where account_id = ?", Long.class,
                userId)).isEqualTo(1);
        assertThat(outboxEventTypes()).containsSubsequence("AccountCreated", "RoleAssigned",
                "NotificationRequested", "AccountActivated");

        // The outbox publisher sends everything to Kafka.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
                jdbc.queryForObject("select count(*) from outbox_event where published_at is null", Long.class))
                .isZero());
    }

    @Test
    void refreshRotatesTokensAndReuseRevokesTheSession() throws Exception {
        activeAccount("rotation@univ.test", ROLE_STUDENT);
        String first = login("rotation@univ.test", PASSWORD).get("refreshToken").asString();

        JsonNode refreshed = refresh(first, 200);
        String second = refreshed.get("refreshToken").asString();
        assertThat(second).isNotEqualTo(first);

        // Replaying the rotated token: rejected, and the whole session is revoked.
        refresh(first, 401);
        refresh(second, 401);
    }

    @Test
    void logoutRevokesTheRefreshToken() throws Exception {
        activeAccount("logout@univ.test", ROLE_STUDENT);
        String refreshToken = login("logout@univ.test", PASSWORD).get("refreshToken").asString();

        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isNoContent());
        refresh(refreshToken, 401);
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        activeAccount("known@univ.test", ROLE_STUDENT);
        for (String email : List.of("known@univ.test", "unknown@univ.test")) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(toJson(Map.of("email", email, "password", "wrong-password-123"))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid email or password."));
        }
    }

    @Test
    void changingThePasswordSignsOutEverySession() throws Exception {
        activeAccount("change@univ.test", ROLE_STUDENT);
        JsonNode session = login("change@univ.test", PASSWORD);

        mvc.perform(post("/api/v1/auth/password")
                        .header("Authorization", bearer(session.get("accessToken").asString()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("currentPassword", PASSWORD, "newPassword", "a-brand-new-password"))))
                .andExpect(status().isNoContent());

        refresh(session.get("refreshToken").asString(), 401);
        login("change@univ.test", "a-brand-new-password");
    }

    @Test
    void validationErrorsUseTheUniformErrorFormat() throws Exception {
        mvc.perform(post("/api/v1/auth/login").header("X-Request-Id", "req-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "not-an-email", "password", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"))
                .andExpect(jsonPath("$.requestId").value("req-42"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("email")));
    }

    @Test
    void jwksPublishesThePublicSigningKeyOnly() throws Exception {
        mvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"))
                .andExpect(jsonPath("$.keys[0].n").isNotEmpty())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }

    // ------------------------------------------------------------ helpers

    private JsonNode refresh(String refreshToken, int expectedStatus) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("refreshToken", refreshToken))))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private UUID publishUserRegistered(UUID userId, String email, List<Map<String, String>> roles) throws Exception {
        UUID eventId = UUID.randomUUID();
        kafka.send("user.events", userId.toString(), userRegisteredEnvelope(eventId, userId, email, roles)).get();
        return eventId;
    }

    private String userRegisteredEnvelope(UUID eventId, UUID userId, String email, List<Map<String, String>> roles) {
        return toJson(Map.of(
                "eventId", eventId.toString(),
                "eventType", "UserRegistered",
                "eventVersion", 1,
                "occurredAt", Instant.now().toString(),
                "producer", "user-service",
                "correlationId", "test-correlation",
                "payload", Map.of("userId", userId.toString(), "email", email, "initialRoles", roles)));
    }

    /** The Notification Service would email this link; tests read it from the outbox. */
    private String activationTokenFromOutbox(UUID userId) {
        String envelope = jdbc.queryForObject("""
                select payload from outbox_event
                where event_type = 'NotificationRequested' and message_key = ?
                order by created_at desc limit 1
                """, String.class, userId.toString());
        String link = json.readTree(envelope).at("/payload/parameters/activationLink").asString();
        return link.substring(link.indexOf("token=") + "token=".length());
    }
}
