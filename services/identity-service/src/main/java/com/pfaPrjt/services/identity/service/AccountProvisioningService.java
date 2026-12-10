package com.pfaPrjt.services.identity.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import com.pfaPrjt.services.identity.dto.AccessDtos;
import com.pfaPrjt.services.identity.entity.Account;
import com.pfaPrjt.services.identity.entity.Role;
import com.pfaPrjt.services.identity.event.IdentityEvents;
import com.pfaPrjt.services.identity.event.OutboxWriter;
import com.pfaPrjt.services.identity.event.Topics;
import com.pfaPrjt.services.identity.repository.AccountRepository;
import com.pfaPrjt.services.identity.repository.RoleAssignmentRepository;
import com.pfaPrjt.services.identity.repository.RoleRepository;

/**
 * README §7.4 step 3: on UserRegistered, create the account in PENDING_ACTIVATION, assign the
 * requested initial roles and send an activation link.
 */
@Service
public class AccountProvisioningService {

    private static final Logger log = LoggerFactory.getLogger(AccountProvisioningService.class);

    private final AccountRepository accounts;
    private final RoleRepository roles;
    private final RoleAssignmentRepository assignments;
    private final AccessAdminService accessAdmin;
    private final ActivationService activation;
    private final OutboxWriter outbox;
    private final Clock clock;

    public AccountProvisioningService(AccountRepository accounts, RoleRepository roles,
            RoleAssignmentRepository assignments, AccessAdminService accessAdmin, ActivationService activation,
            OutboxWriter outbox, Clock clock) {
        this.accounts = accounts;
        this.roles = roles;
        this.assignments = assignments;
        this.accessAdmin = accessAdmin;
        this.activation = activation;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Runs inside the consumer's transaction, together with the processed-event record. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void provision(UserRegistered event) {
        if (accounts.existsById(event.userId())) {
            log.info("Account {} already exists; UserRegistered ignored", event.userId());
            return;
        }
        if (accounts.findByEmailIgnoreCase(event.email()).isPresent()) {
            // Cannot happen while user-service enforces unique emails; never overwrite an account.
            log.error("UserRegistered for {} uses an email that belongs to another account; account not created",
                    event.userId());
            return;
        }

        Account account = accounts.save(Account.pending(event.userId(), event.email().trim(), clock.instant()));
        outbox.append(Topics.IDENTITY_EVENTS, account.getId(), IdentityEvents.ACCOUNT_CREATED,
                new IdentityEvents.AccountCreated(account.getId(), account.getEmail(), account.getStatus().name()));

        for (InitialRole initialRole : event.initialRolesOrEmpty()) {
            Role role = roles.findById(initialRole.roleId()).orElse(null);
            String scope = initialRole.departmentScope();
            if (role == null) {
                log.warn("Initial role {} of user {} does not exist; skipped", initialRole.roleId(), account.getId());
            } else if (scope != null && !scope.matches(AccessDtos.SCOPE_VALUE_PATTERN)) {
                log.warn("Initial role {} of user {} has an invalid scope; skipped", role.getId(), account.getId());
            } else if (!assignments.existsSame(account.getId(), role.getId(), initialRole.departmentScope())) {
                accessAdmin.assign(account, role, initialRole.departmentScope(), event.registeredBy(), true);
            }
        }
        activation.issueLink(account);
        log.info("Account {} created, waiting for activation", account.getId());
    }

    /** Payload of UserRegistered v1 (published by user-service on user.events); only the fields used here. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UserRegistered(UUID userId, String email, List<InitialRole> initialRoles, UUID registeredBy) {

        List<InitialRole> initialRolesOrEmpty() {
            return initialRoles == null ? List.of() : initialRoles;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InitialRole(UUID roleId, String departmentScope) {
    }
}
