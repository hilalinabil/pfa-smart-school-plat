package com.pfaPrjt.services.identity.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Settings under {@code identity.*} (config-repo/identity-service.yml). */
@Validated
@ConfigurationProperties("identity")
public record IdentityProperties(@Valid @NotNull Jwt jwt, @Valid @NotNull Activation activation,
        @Valid @DefaultValue LoginLockout loginLockout) {

    /**
     * @param issuer          {@code iss} claim of every access token
     * @param accessTokenTtl  lifetime of access tokens (short: permission changes apply at the next refresh)
     * @param refreshTokenTtl lifetime of refresh tokens (sliding: each refresh starts a new period)
     */
    public record Jwt(@NotBlank String issuer, @NotNull Duration accessTokenTtl, @NotNull Duration refreshTokenTtl) {
    }

    /**
     * @param tokenTtl    lifetime of an activation link
     * @param linkBaseUrl activation page of the frontend; the token is appended as {@code ?token=}
     * @param logLink     development only: write the activation link to the log, because the
     *                    Notification Service (which sends emails) does not exist yet
     */
    public record Activation(@NotNull Duration tokenTtl, @NotBlank String linkBaseUrl, boolean logLink) {
    }

    /**
     * Temporary lock after repeated failed sign-ins (ISS-2). After {@code maxAttempts} failures the
     * account is locked for {@code baseDelay}; every further failure doubles the delay, up to
     * {@code maxDelay}. A successful sign-in resets the counter. Never permanent, so nobody can
     * lock out a known email for good.
     */
    public record LoginLockout(@DefaultValue("5") @Min(1) int maxAttempts,
            @DefaultValue("1m") @NotNull Duration baseDelay,
            @DefaultValue("30m") @NotNull Duration maxDelay) {

        /** Lock duration after the given number of consecutive failures; zero below the threshold. */
        public Duration delayAfter(int failedAttempts) {
            if (failedAttempts < maxAttempts) {
                return Duration.ZERO;
            }
            int doublings = Math.min(failedAttempts - maxAttempts, 30);
            Duration delay = baseDelay.multipliedBy(1L << doublings);
            return delay.compareTo(maxDelay) > 0 ? maxDelay : delay;
        }
    }
}
