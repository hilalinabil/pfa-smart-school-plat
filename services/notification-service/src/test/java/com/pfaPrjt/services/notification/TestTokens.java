package com.pfaPrjt.services.notification;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

/**
 * Plays the Identity &amp; Access Service in tests: signs access tokens shaped like the real
 * ones (README §8.1) with a test key, and provides the matching decoder.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestTokens {

    static final String ISSUER = "identity-service";
    private static final KeyPair KEYS = generate();

    @Bean
    JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEYS.getPublic()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        return decoder;
    }

    /** A token for {@code userId} holding exactly {@code permissions}, not limited to a department. */
    public static String token(UUID userId, String... permissions) {
        return sign(userId, ISSUER, Instant.now().plusSeconds(900), List.of(permissions), List.of());
    }

    /** Same, with role assignments scoped to {@code departments} ({@code scopes.department}). */
    public static String scopedToken(UUID userId, List<String> departments, String... permissions) {
        return sign(userId, ISSUER, Instant.now().plusSeconds(900), List.of(permissions), departments);
    }

    public static String expiredToken(UUID userId, String... permissions) {
        return sign(userId, ISSUER, Instant.now().minusSeconds(60), List.of(permissions), List.of());
    }

    public static String tokenFromOtherIssuer(UUID userId, String... permissions) {
        return sign(userId, "someone-else", Instant.now().plusSeconds(900), List.of(permissions), List.of());
    }

    private static String sign(UUID userId, String issuer, Instant expiresAt, List<String> permissions,
            List<String> departments) {
        RSAKey key = new RSAKey.Builder((RSAPublicKey) KEYS.getPublic())
                .privateKey((RSAPrivateKey) KEYS.getPrivate()).keyID("test").build();
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(userId.toString())
                .issuedAt(expiresAt.minusSeconds(900))
                .expiresAt(expiresAt)
                .claim("roles", List.of("Test"))
                .claim("perms", permissions)
                .claim("scopes", departments.isEmpty() ? Map.of() : Map.of("department", departments))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).keyId("test").build(),
                claims)).getTokenValue();
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
