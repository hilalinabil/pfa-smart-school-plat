package com.pfaPrjt.platform.gateway.filter;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code gateway.jwt-pre-check.*} (config-repo/api-gateway.yml).
 *
 * @param enabled     turns the filter on
 * @param jwkSetUri   JWKS endpoint of the Identity &amp; Access Service (internal network)
 * @param issuer      expected {@code iss} claim
 * @param publicPaths exact paths reachable without a token (sign-in flow)
 */
@ConfigurationProperties("gateway.jwt-pre-check")
public record JwtPreCheckProperties(boolean enabled, String jwkSetUri, String issuer, List<String> publicPaths) {

    public JwtPreCheckProperties {
        publicPaths = publicPaths == null ? List.of() : List.copyOf(publicPaths);
    }
}
