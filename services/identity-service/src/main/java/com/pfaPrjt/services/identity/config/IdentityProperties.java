package com.pfaPrjt.services.identity.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Settings under {@code identity.*} (config-repo/identity-service.yml). */
@Validated
@ConfigurationProperties("identity")
public record IdentityProperties(@Valid @NotNull Jwt jwt, @Valid @NotNull Activation activation) {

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
}
