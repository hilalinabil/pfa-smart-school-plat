package com.pfaPrjt.services.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.pfaPrjt.services.identity.service.TokenCleanupJob;

/** ISS-1: dead refresh tokens and activation links are deleted after the retention period. */
class TokenCleanupTests extends IntegrationTestSupport {

    private static final Duration DAY = Duration.ofDays(1);

    @Autowired
    private TokenCleanupJob job;

    @Test
    void deletesOnlyTokensDeadForLongerThanTheRetention() {
        UUID account = activeAccount("cleanup@univ.test");
        Instant now = Instant.now();

        refreshToken(account, "refresh-old", now.minus(DAY.multipliedBy(8)));
        refreshToken(account, "refresh-recently-expired", now.minus(DAY));
        refreshToken(account, "refresh-valid", now.plus(DAY));

        activationToken(account, "activation-expired-old", now.minus(DAY.multipliedBy(8)), null);
        activationToken(account, "activation-used-old", now.plus(DAY), now.minus(DAY.multipliedBy(8)));
        activationToken(account, "activation-used-recently", now.plus(DAY), now.minus(DAY));
        activationToken(account, "activation-valid", now.plus(DAY), null);

        job.deleteDeadTokens();

        assertThat(jdbc.queryForList("select token_hash from refresh_token", String.class))
                .containsExactlyInAnyOrder("refresh-recently-expired", "refresh-valid");
        assertThat(jdbc.queryForList("select token_hash from activation_token", String.class))
                .containsExactlyInAnyOrder("activation-used-recently", "activation-valid");
    }

    private void refreshToken(UUID account, String hash, Instant expiresAt) {
        jdbc.update("insert into refresh_token (id, account_id, family_id, token_hash, issued_at, expires_at)"
                + " values (?, ?, ?, ?, ?, ?)", UUID.randomUUID(), account, UUID.randomUUID(), hash,
                Timestamp.from(expiresAt.minus(DAY.multipliedBy(7))), Timestamp.from(expiresAt));
    }

    private void activationToken(UUID account, String hash, Instant expiresAt, Instant usedAt) {
        jdbc.update("insert into activation_token (id, account_id, purpose, token_hash, created_at, expires_at, used_at)"
                + " values (?, ?, 'ACTIVATION', ?, ?, ?, ?)", UUID.randomUUID(), account, hash,
                Timestamp.from(expiresAt.minus(DAY.multipliedBy(3))), Timestamp.from(expiresAt),
                usedAt == null ? null : Timestamp.from(usedAt));
    }
}
