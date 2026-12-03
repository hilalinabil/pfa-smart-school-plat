package com.pfaPrjt.platform.gateway.filter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "gateway.jwt-pre-check.enabled", havingValue = "true")
@EnableConfigurationProperties(JwtPreCheckProperties.class)
class JwtPreCheckConfiguration {

    /** Fetches the public keys once, caches them, and refetches only for an unknown key ID. */
    @Bean
    ReactiveJwtDecoder gatewayJwtDecoder(JwtPreCheckProperties properties) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(properties.jwkSetUri()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
        return decoder;
    }

    @Bean
    JwtPreCheckFilter jwtPreCheckFilter(ReactiveJwtDecoder gatewayJwtDecoder, JwtPreCheckProperties properties) {
        return new JwtPreCheckFilter(gatewayJwtDecoder, properties.publicPaths());
    }
}
