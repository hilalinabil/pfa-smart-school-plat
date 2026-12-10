package com.pfaPrjt.services.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** "Forgot password" (Phase 7): emailed one-time link, no account enumeration, sessions revoked. */
class PasswordResetTests extends IntegrationTestSupport {

    private static final String NEW_PASSWORD = "a-brand-new-passphrase";

    private ResultActions requestReset(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("email", email))));
    }

    private ResultActions confirm(String token, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("token", token, "newPassword", password))));
    }

    private int resetCommands() {
        return jdbc.queryForObject("select count(*) from outbox_event where event_type = 'NotificationRequested'"
                + " and payload like '%\"password-reset\"%'", Integer.class);
    }

    /** The Notification Service would email this link; tests read it from the outbox. */
    private String resetTokenFromOutbox(UUID userId) {
        String envelope = jdbc.queryForObject("""
                select payload from outbox_event
                where event_type = 'NotificationRequested' and message_key = ?
                order by created_at desc limit 1
                """, String.class, userId.toString());
        assertThat(json.readTree(envelope).at("/payload/template").asString()).isEqualTo("password-reset");
        String link = json.readTree(envelope).at("/payload/parameters/resetLink").asString();
        assertThat(link).startsWith("http://localhost/reset-password?token=");
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    @Test
    void resetLinkSetsANewPasswordOnceAndSignsOutEverySession() throws Exception {
        UUID id = activeAccount("alice@univ.test", ROLE_STUDENT);
        String refresh = login("alice@univ.test", PASSWORD).get("refreshToken").asString();

        requestReset("Alice@Univ.test").andExpect(status().isAccepted());
        String token = resetTokenFromOutbox(id);
        // Only the hash is stored.
        assertThat(jdbc.queryForObject("select count(*) from activation_token where token_hash = ?", Integer.class,
                token)).isZero();

        confirm(token, NEW_PASSWORD).andExpect(status().isNoContent());
        login("alice@univ.test", NEW_PASSWORD);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("email", "alice@univ.test", "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("refreshToken", refresh)))).andExpect(status().isUnauthorized());
        confirm(token, "yet-another-passphrase").andExpect(status().isBadRequest());
        assertThat(outboxEventTypes()).contains("PasswordChanged");
    }

    @Test
    void theAnswerIsTheSameForUnknownPendingAndActiveAccounts() throws Exception {
        activeAccount("alice@univ.test", ROLE_STUDENT);
        jdbc.update("insert into account (id, email, status, created_at) values (?, 'pending@univ.test',"
                + " 'PENDING_ACTIVATION', now())", UUID.randomUUID());

        String unknown = requestReset("nobody@univ.test").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String pending = requestReset("pending@univ.test").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String active = requestReset("alice@univ.test").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        assertThat(unknown).isEqualTo(pending).isEqualTo(active);
        assertThat(resetCommands()).isEqualTo(1);
    }

    @Test
    void repeatedRequestsAreThrottledAndANewLinkReplacesTheOldOne() throws Exception {
        UUID id = activeAccount("alice@univ.test", ROLE_STUDENT);
        requestReset("alice@univ.test").andExpect(status().isAccepted());
        String first = resetTokenFromOutbox(id);
        requestReset("alice@univ.test").andExpect(status().isAccepted());
        assertThat(resetCommands()).isEqualTo(1);           // within min-interval: ignored

        jdbc.update("update activation_token set created_at = created_at - interval '2 minutes'");
        requestReset("alice@univ.test").andExpect(status().isAccepted());
        assertThat(resetCommands()).isEqualTo(2);
        String second = resetTokenFromOutbox(id);

        confirm(first, NEW_PASSWORD).andExpect(status().isBadRequest());
        confirm(second, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void expiredLinksAndActivationLinksDoNotResetPasswords() throws Exception {
        UUID id = activeAccount("alice@univ.test", ROLE_STUDENT);
        requestReset("alice@univ.test");
        String token = resetTokenFromOutbox(id);
        jdbc.update("update activation_token set expires_at = ?", Timestamp.from(Instant.now().minusSeconds(1)));
        confirm(token, NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This password reset link is invalid or has expired."));

        // A reset token is not an activation token, and the reverse.
        jdbc.update("update activation_token set expires_at = ?", Timestamp.from(Instant.now().plusSeconds(600)));
        mvc.perform(post("/api/v1/auth/activate").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("token", token, "password", NEW_PASSWORD))))
                .andExpect(status().isBadRequest());
        login("alice@univ.test", PASSWORD);
    }

    @Test
    void aResetUnlocksAnAccountLockedByFailedSignIns() throws Exception {
        UUID id = activeAccount("alice@univ.test", ROLE_STUDENT);
        jdbc.update("update credential set failed_attempts = 9, locked_until = ? where account_id = ?",
                Timestamp.from(Instant.now().plusSeconds(1800)), id);
        requestReset("alice@univ.test");
        confirm(resetTokenFromOutbox(id), NEW_PASSWORD).andExpect(status().isNoContent());
        login("alice@univ.test", NEW_PASSWORD);
    }

    @Test
    void invalidInputIsRejected() throws Exception {
        requestReset("not-an-email").andExpect(status().isBadRequest());
        confirm("whatever", "short").andExpect(status().isBadRequest());
    }

    @Test
    void changingThePasswordIsAnEventToo() throws Exception {
        activeAccount("alice@univ.test", ROLE_STUDENT);
        String access = accessToken("alice@univ.test");
        mvc.perform(post("/api/v1/auth/password").header("Authorization", bearer(access))
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD))))
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select payload from outbox_event where event_type = 'PasswordChanged'",
                String.class)).contains("\"method\":\"CHANGE\"");
    }
}
