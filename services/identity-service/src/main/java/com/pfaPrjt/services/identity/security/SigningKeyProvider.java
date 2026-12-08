package com.pfaPrjt.services.identity.security;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;

/**
 * RSA key pairs that sign access tokens, stored in identity_db so that every replica signs
 * with the same key and serves the same JWKS.
 *
 * <p>On the first start, one instance generates the key under a PostgreSQL advisory lock;
 * the other instances wait for the lock and then read the same key.
 */
@Component
public class SigningKeyProvider {

    private static final Logger log = LoggerFactory.getLogger(SigningKeyProvider.class);
    private static final long KEY_INIT_LOCK = 0x1D_E7_17_01L;
    private static final int KEY_SIZE = 2048;

    private final RSAKey activeKey;
    private final JWKSet publicJwkSet;

    public SigningKeyProvider(JdbcTemplate jdbc, TransactionTemplate transactions, Clock clock) {
        List<RSAKey> keys = transactions.execute(status -> {
            jdbc.queryForObject("select pg_advisory_xact_lock(?)", Object.class, KEY_INIT_LOCK);
            List<RSAKey> existing = loadKeys(jdbc);
            if (existing.stream().noneMatch(SigningKeyProvider::isActive)) {
                RSAKey generated = generate();
                jdbc.update("""
                        insert into signing_key (kid, algorithm, public_key, private_key, created_at, active)
                        values (?, 'RS256', ?, ?, ?, true)
                        """,
                        generated.getKeyID(),
                        encode(publicKey(generated).getEncoded()),
                        encode(privateKey(generated).getEncoded()),
                        Timestamp.from(clock.instant()));
                log.info("Generated a new token signing key {}", generated.getKeyID());
                return loadKeys(jdbc);
            }
            return existing;
        });
        this.activeKey = keys.stream().filter(SigningKeyProvider::isActive).findFirst().orElseThrow();
        this.publicJwkSet = new JWKSet(keys.stream().map(key -> (com.nimbusds.jose.jwk.JWK) key.toPublicJWK()).toList());
    }

    /** Active private + public key, used to sign. */
    public RSAKey activeKey() {
        return activeKey;
    }

    public RSAPublicKey activePublicKey() {
        return publicKey(activeKey);
    }

    /** Public keys only, for the JWKS endpoint. Retired keys stay listed so older tokens still verify. */
    public JWKSet publicJwkSet() {
        return publicJwkSet;
    }

    private static List<RSAKey> loadKeys(JdbcTemplate jdbc) {
        return jdbc.query("select kid, public_key, private_key, active from signing_key order by created_at",
                (rs, row) -> {
                    RSAKey.Builder builder = new RSAKey.Builder(decodePublic(rs.getString("public_key")))
                            .keyID(rs.getString("kid"))
                            .keyUse(KeyUse.SIGNATURE)
                            .algorithm(JWSAlgorithm.RS256);
                    // Retired keys are loaded without their private part: verification only.
                    if (rs.getBoolean("active")) {
                        builder.privateKey(decodePrivate(rs.getString("private_key")));
                    }
                    return builder.build();
                });
    }

    /** Only the active key is loaded with its private part. */
    private static boolean isActive(RSAKey key) {
        return key.isPrivate();
    }

    private static RSAKey generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_SIZE);
            KeyPair pair = generator.generateKeyPair();
            return new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                    .privateKey((RSAPrivateKey) pair.getPrivate())
                    .keyID(UUID.randomUUID().toString())
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .build();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("RSA not available", e);
        }
    }

    private static RSAPublicKey publicKey(RSAKey key) {
        try {
            return key.toRSAPublicKey();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static RSAPrivateKey privateKey(RSAKey key) {
        try {
            return key.toRSAPrivateKey();
        } catch (com.nimbusds.jose.JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static RSAPublicKey decodePublic(String base64) {
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Invalid stored public key", e);
        }
    }

    private static RSAPrivateKey decodePrivate(String base64) {
        try {
            return (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Invalid stored private key", e);
        }
    }
}
