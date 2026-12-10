package com.pfaPrjt.services.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.identity.config.IdentityProperties;
import com.pfaPrjt.services.identity.dto.AuthDtos.MeResponse;
import com.pfaPrjt.services.identity.dto.AuthDtos.TokenResponse;
import com.pfaPrjt.services.identity.entity.Account;
import com.pfaPrjt.services.identity.entity.AccountStatus;
import com.pfaPrjt.services.identity.entity.Credential;
import com.pfaPrjt.services.identity.entity.RefreshToken;
import com.pfaPrjt.services.identity.error.ApiException;
import com.pfaPrjt.services.identity.event.IdentityEvents;
import com.pfaPrjt.services.identity.event.OutboxWriter;
import com.pfaPrjt.services.identity.event.Topics;
import com.pfaPrjt.services.identity.repository.AccountRepository;
import com.pfaPrjt.services.identity.repository.CredentialRepository;
import com.pfaPrjt.services.identity.repository.RefreshTokenRepository;
import com.pfaPrjt.services.identity.repository.RoleAssignmentRepository;
import com.pfaPrjt.services.identity.security.AccessTokenIssuer;
import com.pfaPrjt.services.identity.security.EffectiveAccess;
import com.pfaPrjt.services.identity.security.SecureTokens;

/** Sign-in, token refresh with rotation, sign-out and password change. */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String INVALID_CREDENTIALS = "Invalid email or password.";
    private static final String INVALID_REFRESH = "Invalid or expired refresh token. Sign in again.";

    private final AccountRepository accounts;
    private final CredentialRepository credentials;
    private final RoleAssignmentRepository assignments;
    private final RefreshTokenRepository refreshTokens;
    private final AccessTokenIssuer accessTokenIssuer;
    private final PasswordEncoder passwordEncoder;
    private final OutboxWriter outbox;
    private final IdentityProperties.Jwt settings;
    private final IdentityProperties.LoginLockout lockout;
    private final Clock clock;
    /** Compared against when the account does not exist, so response time does not reveal it. */
    private final String dummyHash;

    public AuthService(AccountRepository accounts, CredentialRepository credentials,
            RoleAssignmentRepository assignments, RefreshTokenRepository refreshTokens,
            AccessTokenIssuer accessTokenIssuer, PasswordEncoder passwordEncoder, OutboxWriter outbox,
            IdentityProperties properties, Clock clock) {
        this.accounts = accounts;
        this.credentials = credentials;
        this.assignments = assignments;
        this.refreshTokens = refreshTokens;
        this.accessTokenIssuer = accessTokenIssuer;
        this.passwordEncoder = passwordEncoder;
        this.outbox = outbox;
        this.settings = properties.jwt();
        this.lockout = properties.loginLockout();
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(SecureTokens.newToken());
    }

    /**
     * Repeated failures lock the account temporarily (see {@link IdentityProperties.LoginLockout}).
     * A locked account gets the same 401 as a wrong password, even with the right one, so the
     * response never tells whether an email exists or is locked. Attempts during a lock are not
     * counted, so an attacker cannot keep extending it. The counter is committed even though the
     * call then fails with 401.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse login(String email, String password) {
        Instant now = clock.instant();
        Optional<Account> found = accounts.findByEmailIgnoreCase(email.trim());
        Optional<Credential> credential = found.flatMap(account -> credentials.findByIdForUpdate(account.getId()));
        String hash = credential.map(Credential::getPasswordHash).orElse(dummyHash);
        boolean matches = passwordEncoder.matches(password, hash);
        if (credential.isEmpty()) {
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        Credential stored = credential.get();
        if (stored.isLocked(now)) {
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        if (!matches) {
            recordFailure(stored, now);
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        Account account = found.get();
        if (account.getStatus() == AccountStatus.DEACTIVATED) {
            throw ApiException.forbidden("This account is deactivated. Contact an administrator.");
        }
        stored.recordSuccessfulSignIn();
        log.info("Account {} signed in", account.getId());
        return issueTokens(account, UUID.randomUUID(), now).response();
    }

    private void recordFailure(Credential credential, Instant now) {
        int failures = credential.recordFailedAttempt();
        Duration delay = lockout.delayAfter(failures);
        if (!delay.isZero()) {
            credential.lockUntil(now.plus(delay));
            log.warn("Account {} locked for {} after {} failed sign-ins in a row",
                    credential.getAccountId(), delay, failures);
        }
    }

    /**
     * Rotation: the presented token is revoked and replaced. Presenting a token that was already
     * rotated means it was stolen or replayed, so the whole sign-in session (family) is revoked.
     * Revocations are committed even though the call then fails with 401.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse refresh(String rawToken) {
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findByTokenHashForUpdate(SecureTokens.hash(rawToken))
                .orElseThrow(() -> ApiException.unauthorized(INVALID_REFRESH));
        if (current.wasRotated()) {
            int revoked = refreshTokens.revokeFamily(current.getFamilyId(), now);
            log.warn("Reuse of a rotated refresh token for account {}: revoked {} token(s) of the session",
                    current.getAccountId(), revoked);
            throw ApiException.unauthorized(INVALID_REFRESH);
        }
        if (current.isRevoked() || current.isExpired(now)) {
            throw ApiException.unauthorized(INVALID_REFRESH);
        }
        Account account = accounts.findById(current.getAccountId())
                .orElseThrow(() -> ApiException.unauthorized(INVALID_REFRESH));
        if (!account.isActive()) {
            refreshTokens.revokeAllOfAccount(account.getId(), now);
            throw ApiException.unauthorized(INVALID_REFRESH);
        }

        Issued issued = issueTokens(account, current.getFamilyId(), now);
        current.rotateTo(issued.refreshToken(), now);
        return issued.response();
    }

    /** Ends the sign-in session the token belongs to. Always succeeds, even for unknown tokens. */
    @Transactional
    public void logout(String rawToken) {
        refreshTokens.findByTokenHashForUpdate(SecureTokens.hash(rawToken))
                .ifPresent(token -> refreshTokens.revokeFamily(token.getFamilyId(), clock.instant()));
    }

    /** Changes the password and signs out every session of the account. */
    @Transactional
    public void changePassword(UUID accountId, String currentPassword, String newPassword) {
        Credential credential = credentials.findById(accountId)
                .orElseThrow(() -> ApiException.forbidden("This account has no password yet."));
        if (!passwordEncoder.matches(currentPassword, credential.getPasswordHash())) {
            throw ApiException.badRequest("The current password is incorrect.");
        }
        if (currentPassword.equals(newPassword)) {
            throw ApiException.badRequest("The new password must differ from the current one.");
        }
        Instant now = clock.instant();
        credential.changePassword(passwordEncoder.encode(newPassword), now);
        refreshTokens.revokeAllOfAccount(accountId, now);
        outbox.append(Topics.IDENTITY_EVENTS, accountId, IdentityEvents.PASSWORD_CHANGED,
                new IdentityEvents.PasswordChanged(accountId, "CHANGE", now));
        log.info("Account {} changed its password; all sessions revoked", accountId);
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID accountId) {
        Account account = accounts.findById(accountId)
                .orElseThrow(() -> ApiException.notFound("Account not found."));
        EffectiveAccess access = EffectiveAccess.of(assignments.findAllWithRoleByAccountId(accountId));
        return new MeResponse(account.getId(), account.getEmail(), account.getStatus().name(),
                access.roles(), access.permissions(), access.scopes());
    }

    private Issued issueTokens(Account account, UUID familyId, Instant now) {
        AccessTokenIssuer.IssuedAccessToken access =
                accessTokenIssuer.issue(account, assignments.findAllWithRoleByAccountId(account.getId()));
        String refresh = SecureTokens.newToken();
        Instant refreshExpiresAt = now.plus(settings.refreshTokenTtl());
        RefreshToken stored = refreshTokens.save(new RefreshToken(account.getId(), familyId,
                SecureTokens.hash(refresh), now, refreshExpiresAt));
        TokenResponse response = new TokenResponse("Bearer", access.value(), settings.accessTokenTtl().toSeconds(),
                access.expiresAt(), refresh, refreshExpiresAt);
        return new Issued(response, stored);
    }

    private record Issued(TokenResponse response, RefreshToken refreshToken) {
    }
}
