package com.pfaPrjt.services.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.identity.repository.ActivationTokenRepository;
import com.pfaPrjt.services.identity.repository.RefreshTokenRepository;

/**
 * Nightly removal of refresh tokens and activation links that can no longer be used.
 *
 * <p>Tokens are kept for {@link #RETENTION} after they expire (or, for activation links, after
 * they are used), for troubleshooting and so that the reuse of a recently rotated refresh token
 * is still detected. Running on several replicas at once is harmless: the deletes are idempotent.
 */
@Component
public class TokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);
    static final Duration RETENTION = Duration.ofDays(7);

    private final RefreshTokenRepository refreshTokens;
    private final ActivationTokenRepository activationTokens;
    private final Clock clock;

    public TokenCleanupJob(RefreshTokenRepository refreshTokens, ActivationTokenRepository activationTokens,
            Clock clock) {
        this.refreshTokens = refreshTokens;
        this.activationTokens = activationTokens;
        this.clock = clock;
    }

    @Scheduled(cron = "${identity.token-cleanup.cron:0 45 3 * * *}")
    @Transactional
    public void deleteDeadTokens() {
        Instant before = clock.instant().minus(RETENTION);
        int refresh = refreshTokens.deleteExpiredBefore(before);
        int activation = activationTokens.deleteDeadBefore(before);
        log.info("Token cleanup: deleted {} refresh token(s) and {} activation link(s)", refresh, activation);
    }
}
