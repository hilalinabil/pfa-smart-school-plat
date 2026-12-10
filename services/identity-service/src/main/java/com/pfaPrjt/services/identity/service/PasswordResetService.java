package com.pfaPrjt.services.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import com.pfaPrjt.services.identity.config.IdentityProperties;
import com.pfaPrjt.services.identity.entity.Account;
import com.pfaPrjt.services.identity.entity.AccountStatus;
import com.pfaPrjt.services.identity.entity.ActivationToken;
import com.pfaPrjt.services.identity.entity.ActivationToken.Purpose;
import com.pfaPrjt.services.identity.entity.Credential;
import com.pfaPrjt.services.identity.error.ApiException;
import com.pfaPrjt.services.identity.event.IdentityEvents;
import com.pfaPrjt.services.identity.event.OutboxWriter;
import com.pfaPrjt.services.identity.event.Topics;
import com.pfaPrjt.services.identity.repository.AccountRepository;
import com.pfaPrjt.services.identity.repository.ActivationTokenRepository;
import com.pfaPrjt.services.identity.repository.CredentialRepository;
import com.pfaPrjt.services.identity.repository.RefreshTokenRepository;
import com.pfaPrjt.services.identity.security.SecureTokens;

/**
 * "Forgot password": an emailed one-time link to choose a new password.
 *
 * <ul>
 * <li>The request never tells whether the email has an account (same answer every time).</li>
 * <li>Only ACTIVE accounts get a link; at most one per account per {@code min-interval}.</li>
 * <li>A new link replaces the previous one; a link works once and expires after {@code token-ttl}.</li>
 * <li>Setting the new password signs out every session and clears a sign-in lockout.</li>
 * </ul>
 */
@Service
public class PasswordResetService {

    static final String TEMPLATE_PASSWORD_RESET = "password-reset";
    private static final String INVALID = "This password reset link is invalid or has expired.";

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final AccountRepository accounts;
    private final ActivationTokenRepository tokens;
    private final CredentialRepository credentials;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final OutboxWriter outbox;
    private final IdentityProperties.PasswordReset settings;
    private final boolean logLink;
    private final Clock clock;

    public PasswordResetService(AccountRepository accounts, ActivationTokenRepository tokens,
            CredentialRepository credentials, RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
            OutboxWriter outbox, IdentityProperties properties, Clock clock) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.credentials = credentials;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.outbox = outbox;
        this.settings = properties.passwordReset();
        this.logLink = properties.activation().logLink();
        this.clock = clock;
    }

    @Transactional
    public void request(String email) {
        Instant now = clock.instant();
        Account account = accounts.findByEmailIgnoreCase(email.strip()).orElse(null);
        if (account == null || account.getStatus() != AccountStatus.ACTIVE) {
            log.info("Password reset requested for an unknown or inactive account; nothing sent");
            return;
        }
        if (tokens.existsByAccountIdAndPurposeAndCreatedAtAfter(account.getId(), Purpose.PASSWORD_RESET,
                now.minus(settings.minInterval()))) {
            log.info("Password reset for account {} requested again too soon; ignored", account.getId());
            return;
        }
        tokens.invalidateAllOfAccount(account.getId(), Purpose.PASSWORD_RESET, now);
        String token = SecureTokens.newToken();
        Instant expiresAt = now.plus(settings.tokenTtl());
        tokens.save(new ActivationToken(account.getId(), Purpose.PASSWORD_RESET, SecureTokens.hash(token), now,
                expiresAt));
        String link = UriComponentsBuilder.fromUriString(settings.linkBaseUrl()).queryParam("token", token)
                .build().toUriString();
        outbox.append(Topics.NOTIFICATION_COMMANDS, account.getId(), IdentityEvents.NOTIFICATION_REQUESTED,
                new IdentityEvents.NotificationRequested(account.getId(), account.getEmail(), "EMAIL",
                        TEMPLATE_PASSWORD_RESET, Map.of("resetLink", link, "expiresAt", expiresAt.toString())));
        log.info("Password reset link issued for account {}", account.getId());
        if (logLink) {
            log.info("DEVELOPMENT ONLY - password reset link for {}: {}", account.getEmail(), link);
        }
    }

    @Transactional
    public void confirm(String rawToken, String newPassword) {
        Instant now = clock.instant();
        ActivationToken token = tokens.findByTokenHashForUpdate(SecureTokens.hash(rawToken), Purpose.PASSWORD_RESET)
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> ApiException.badRequest(INVALID));
        Account account = accounts.findById(token.getAccountId())
                .filter(a -> a.getStatus() == AccountStatus.ACTIVE)
                .orElseThrow(() -> ApiException.badRequest(INVALID));
        Credential credential = credentials.findByIdForUpdate(account.getId())
                .orElseThrow(() -> ApiException.badRequest(INVALID));

        token.markUsed(now);
        credential.changePassword(passwordEncoder.encode(newPassword), now);
        credential.recordSuccessfulSignIn();     // clears failed attempts and any lock
        refreshTokens.revokeAllOfAccount(account.getId(), now);
        outbox.append(Topics.IDENTITY_EVENTS, account.getId(), IdentityEvents.PASSWORD_CHANGED,
                new IdentityEvents.PasswordChanged(account.getId(), "RESET", now));
        log.info("Account {} reset its password; all sessions revoked", account.getId());
    }
}
