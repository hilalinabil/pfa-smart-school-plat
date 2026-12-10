package com.pfaPrjt.services.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import com.pfaPrjt.services.identity.config.IdentityProperties;
import com.pfaPrjt.services.identity.entity.Account;
import com.pfaPrjt.services.identity.entity.AccountStatus;
import com.pfaPrjt.services.identity.entity.ActivationToken;
import com.pfaPrjt.services.identity.entity.Credential;
import com.pfaPrjt.services.identity.error.ApiException;
import com.pfaPrjt.services.identity.event.IdentityEvents;
import com.pfaPrjt.services.identity.event.OutboxWriter;
import com.pfaPrjt.services.identity.event.Topics;
import com.pfaPrjt.services.identity.repository.AccountRepository;
import com.pfaPrjt.services.identity.repository.ActivationTokenRepository;
import com.pfaPrjt.services.identity.repository.CredentialRepository;
import com.pfaPrjt.services.identity.security.SecureTokens;

/** Activation links (README §7.4 steps 3-4): issue a one-time link, then set the first password. */
@Service
public class ActivationService {

    static final String TEMPLATE_ACCOUNT_ACTIVATION = "account-activation";

    private static final Logger log = LoggerFactory.getLogger(ActivationService.class);

    private final AccountRepository accounts;
    private final ActivationTokenRepository activationTokens;
    private final CredentialRepository credentials;
    private final PasswordEncoder passwordEncoder;
    private final OutboxWriter outbox;
    private final IdentityProperties.Activation settings;
    private final Clock clock;

    public ActivationService(AccountRepository accounts, ActivationTokenRepository activationTokens,
            CredentialRepository credentials, PasswordEncoder passwordEncoder, OutboxWriter outbox,
            IdentityProperties properties, Clock clock) {
        this.accounts = accounts;
        this.activationTokens = activationTokens;
        this.credentials = credentials;
        this.passwordEncoder = passwordEncoder;
        this.outbox = outbox;
        this.settings = properties.activation();
        this.clock = clock;
    }

    /**
     * Creates a new activation link (previous ones stop working) and asks the Notification
     * Service to send it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void issueLink(Account account) {
        Instant now = clock.instant();
        activationTokens.invalidateAllOfAccount(account.getId(), ActivationToken.Purpose.ACTIVATION, now);
        String token = SecureTokens.newToken();
        Instant expiresAt = now.plus(settings.tokenTtl());
        activationTokens.save(new ActivationToken(account.getId(), ActivationToken.Purpose.ACTIVATION,
                SecureTokens.hash(token), now, expiresAt));

        String link = UriComponentsBuilder.fromUriString(settings.linkBaseUrl())
                .queryParam("token", token)
                .build()
                .toUriString();
        outbox.append(Topics.NOTIFICATION_COMMANDS, account.getId(), IdentityEvents.NOTIFICATION_REQUESTED,
                new IdentityEvents.NotificationRequested(account.getId(), account.getEmail(), "EMAIL",
                        TEMPLATE_ACCOUNT_ACTIVATION,
                        Map.of("activationLink", link, "expiresAt", expiresAt.toString())));
        if (settings.logLink()) {
            log.info("DEVELOPMENT ONLY - activation link for {}: {}", account.getEmail(), link);
        }
    }

    /** Sets the first password; the account becomes ACTIVE. */
    @Transactional
    public void activate(String rawToken, String password) {
        Instant now = clock.instant();
        ActivationToken token = activationTokens.findByTokenHashForUpdate(SecureTokens.hash(rawToken),
                        ActivationToken.Purpose.ACTIVATION)
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> ApiException.badRequest("This activation link is invalid or has expired."));
        Account account = accounts.findById(token.getAccountId())
                .orElseThrow(() -> ApiException.badRequest("This activation link is invalid or has expired."));
        if (account.getStatus() != AccountStatus.PENDING_ACTIVATION) {
            throw ApiException.badRequest("This activation link is invalid or has expired.");
        }

        token.markUsed(now);
        credentials.save(new Credential(account.getId(), passwordEncoder.encode(password), now));
        account.activate(now);
        outbox.append(Topics.IDENTITY_EVENTS, account.getId(), IdentityEvents.ACCOUNT_ACTIVATED,
                new IdentityEvents.AccountActivated(account.getId(), now));
        log.info("Account {} activated", account.getId());
    }
}
