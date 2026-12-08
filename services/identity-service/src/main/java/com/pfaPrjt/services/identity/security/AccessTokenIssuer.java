package com.pfaPrjt.services.identity.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import com.pfaPrjt.services.identity.config.IdentityProperties;
import com.pfaPrjt.services.identity.entity.Account;
import com.pfaPrjt.services.identity.entity.RoleAssignment;

/**
 * Builds the access token described in README §8.1 "What the token carries":
 * {@code sub}, {@code roles} (display only), {@code perms} (effective permissions: union of
 * the permissions of all roles) and {@code scopes} (scope values of the role assignments).
 */
@Component
public class AccessTokenIssuer {

    public static final String CLAIM_EMAIL = "email";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_PERMISSIONS = "perms";
    public static final String CLAIM_SCOPES = "scopes";

    private final JwtEncoder encoder;
    private final SigningKeyProvider keys;
    private final IdentityProperties.Jwt settings;
    private final Clock clock;

    public AccessTokenIssuer(JwtEncoder encoder, SigningKeyProvider keys, IdentityProperties properties, Clock clock) {
        this.encoder = encoder;
        this.keys = keys;
        this.settings = properties.jwt();
        this.clock = clock;
    }

    public IssuedAccessToken issue(Account account, Collection<RoleAssignment> assignments) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(settings.accessTokenTtl());

        EffectiveAccess access = EffectiveAccess.of(assignments);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(settings.issuer())
                .subject(account.getId().toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(CLAIM_EMAIL, account.getEmail())
                .claim(CLAIM_ROLES, access.roles())
                .claim(CLAIM_PERMISSIONS, access.permissions())
                .claim(CLAIM_SCOPES, access.scopes())
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keys.activeKey().getKeyID()).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedAccessToken(token, expiresAt);
    }

    public record IssuedAccessToken(String value, Instant expiresAt) {
    }
}
