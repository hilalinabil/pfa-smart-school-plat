package com.pfaPrjt.services.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** ISS-2: temporary lock after repeated failed sign-ins. Defaults: 5 attempts, 1 min doubling, max 30 min. */
class LoginLockoutTests extends IntegrationTestSupport {

    private static final String EMAIL = "lockout@univ.test";

    @Test
    void fiveFailuresLockTheAccountEvenForTheRightPassword() throws Exception {
        UUID id = activeAccount(EMAIL, ROLE_STUDENT);

        for (int i = 0; i < 4; i++) {
            attempt("wrong-password").andExpect(status().isUnauthorized());
        }
        assertThat(lockedUntil(id)).isNull();

        attempt("wrong-password").andExpect(status().isUnauthorized());
        assertThat(lockedUntil(id)).isCloseTo(Instant.now().plus(Duration.ofMinutes(1)), within(10, ChronoUnit.SECONDS));

        // Same generic answer while locked, even with the right password; it does not extend the lock.
        Instant lockEnd = lockedUntil(id);
        attempt(PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));
        attempt("wrong-password").andExpect(status().isUnauthorized());
        assertThat(lockedUntil(id)).isEqualTo(lockEnd);
        assertThat(failedAttempts(id)).isEqualTo(5);

        // Once the lock is over, the right password works and resets the counter.
        expireLock(id);
        attempt(PASSWORD).andExpect(status().isOk());
        assertThat(failedAttempts(id)).isZero();
        assertThat(lockedUntil(id)).isNull();
    }

    @Test
    void everyFurtherFailureDoublesTheLockUpToTheMaximum() throws Exception {
        UUID id = activeAccount(EMAIL, ROLE_STUDENT);
        for (int i = 0; i < 5; i++) {
            attempt("wrong-password");
        }

        expireLock(id);
        attempt("wrong-password").andExpect(status().isUnauthorized());
        assertThat(failedAttempts(id)).isEqualTo(6);
        assertThat(lockedUntil(id)).isCloseTo(Instant.now().plus(Duration.ofMinutes(2)), within(10, ChronoUnit.SECONDS));

        jdbc.update("update credential set failed_attempts = 40 where account_id = ?", id);
        expireLock(id);
        attempt("wrong-password").andExpect(status().isUnauthorized());
        assertThat(lockedUntil(id)).isCloseTo(Instant.now().plus(Duration.ofMinutes(30)), within(10, ChronoUnit.SECONDS));
    }

    @Test
    void unknownEmailGetsTheSameAnswer() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "nobody@univ.test", "password", PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));
    }

    private ResultActions attempt(String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("email", EMAIL, "password", password))));
    }

    private Instant lockedUntil(UUID id) {
        Timestamp value = jdbc.queryForObject("select locked_until from credential where account_id = ?",
                Timestamp.class, id);
        return value == null ? null : value.toInstant();
    }

    private int failedAttempts(UUID id) {
        return jdbc.queryForObject("select failed_attempts from credential where account_id = ?", Integer.class, id);
    }

    private void expireLock(UUID id) {
        jdbc.update("update credential set locked_until = ? where account_id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), id);
    }
}
