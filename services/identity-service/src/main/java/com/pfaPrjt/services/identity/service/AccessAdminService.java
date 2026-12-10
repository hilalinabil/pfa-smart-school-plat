package com.pfaPrjt.services.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.identity.dto.AccessDtos.AccountResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.AssignmentResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.PermissionResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.RoleResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.ScopeResponse;
import com.pfaPrjt.services.identity.entity.Account;
import com.pfaPrjt.services.identity.entity.AccountStatus;
import com.pfaPrjt.services.identity.entity.Permission;
import com.pfaPrjt.services.identity.entity.Role;
import com.pfaPrjt.services.identity.entity.RoleAssignment;
import com.pfaPrjt.services.identity.error.ApiException;
import com.pfaPrjt.services.identity.event.IdentityEvents;
import com.pfaPrjt.services.identity.event.OutboxWriter;
import com.pfaPrjt.services.identity.event.Topics;
import com.pfaPrjt.services.identity.repository.AccountRepository;
import com.pfaPrjt.services.identity.repository.CredentialRepository;
import com.pfaPrjt.services.identity.repository.PermissionRepository;
import com.pfaPrjt.services.identity.repository.RefreshTokenRepository;
import com.pfaPrjt.services.identity.repository.RoleAssignmentRepository;
import com.pfaPrjt.services.identity.repository.RoleRepository;

/**
 * Administration of the access model (README §7.5, §8.1): roles and their permissions,
 * role assignments, and account status. Every change publishes an event on identity.events
 * (read by the Audit Service) and is checked by {@link AdminLockoutGuard}.
 */
@Service
public class AccessAdminService {

    private final PermissionRepository permissions;
    private final RoleRepository roles;
    private final AccountRepository accounts;
    private final CredentialRepository credentials;
    private final RoleAssignmentRepository assignments;
    private final RefreshTokenRepository refreshTokens;
    private final ActivationService activation;
    private final AdminLockoutGuard lockoutGuard;
    private final OutboxWriter outbox;
    private final Clock clock;

    public AccessAdminService(PermissionRepository permissions, RoleRepository roles, AccountRepository accounts,
            CredentialRepository credentials, RoleAssignmentRepository assignments,
            RefreshTokenRepository refreshTokens, ActivationService activation, AdminLockoutGuard lockoutGuard,
            OutboxWriter outbox, Clock clock) {
        this.permissions = permissions;
        this.roles = roles;
        this.accounts = accounts;
        this.credentials = credentials;
        this.assignments = assignments;
        this.refreshTokens = refreshTokens;
        this.activation = activation;
        this.lockoutGuard = lockoutGuard;
        this.outbox = outbox;
        this.clock = clock;
    }

    // ------------------------------------------------------------ permissions and roles

    @Transactional(readOnly = true)
    public List<PermissionResponse> listPermissions() {
        return permissions.findAllByOrderByCodeAsc().stream()
                .map(p -> new PermissionResponse(p.getCode(), p.getOwningService(), p.getDescription()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles() {
        return roles.findAllWithPermissions().stream().map(AccessAdminService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public RoleResponse getRole(UUID roleId) {
        return toResponse(findRole(roleId));
    }

    @Transactional
    public RoleResponse createRole(String name, String description, Set<String> permissionCodes, UUID actor) {
        String trimmedName = name.trim();
        if (roles.existsByNameIgnoreCaseExcluding(trimmedName, null)) {
            throw ApiException.conflict("A role with this name already exists.");
        }
        Role role = roles.save(new Role(trimmedName, blankToNull(description), resolvePermissions(permissionCodes),
                clock.instant()));
        outbox.append(Topics.IDENTITY_EVENTS, role.getId(), IdentityEvents.ROLE_CREATED,
                new IdentityEvents.RoleCreated(role.getId(), role.getName(), sorted(role.permissionCodes()), actor));
        return toResponse(role);
    }

    /**
     * Renames a role and/or replaces its permissions. Holders get the new permissions in their
     * next access token (README §7.5).
     */
    @Transactional
    public RoleResponse updateRole(UUID roleId, String name, String description, Set<String> permissionCodes,
            UUID actor) {
        AdminLockoutGuard.Check check = lockoutGuard.begin();
        Role role = findRole(roleId);
        String trimmedName = name.trim();
        if (roles.existsByNameIgnoreCaseExcluding(trimmedName, roleId)) {
            throw ApiException.conflict("A role with this name already exists.");
        }
        Set<String> before = role.permissionCodes();
        role.update(trimmedName, blankToNull(description), resolvePermissions(permissionCodes), clock.instant());
        check.verify();

        Set<String> after = role.permissionCodes();
        if (!before.equals(after)) {
            Set<String> added = new HashSet<>(after);
            added.removeAll(before);
            Set<String> removed = new HashSet<>(before);
            removed.removeAll(after);
            outbox.append(Topics.IDENTITY_EVENTS, role.getId(), IdentityEvents.ROLE_PERMISSIONS_CHANGED,
                    new IdentityEvents.RolePermissionsChanged(role.getId(), role.getName(), sorted(after),
                            sorted(added), sorted(removed), actor));
        }
        return toResponse(role);
    }

    /** Only a role that nobody holds can be deleted (README §8 safeguards). */
    @Transactional
    public void deleteRole(UUID roleId, UUID actor) {
        Role role = findRole(roleId);
        long holders = assignments.countByRoleId(roleId);
        if (holders > 0) {
            throw ApiException.conflict("This role is still assigned to " + holders
                    + " user(s). Revoke or replace those assignments first.");
        }
        roles.delete(role);
        outbox.append(Topics.IDENTITY_EVENTS, role.getId(), IdentityEvents.ROLE_DELETED,
                new IdentityEvents.RoleDeleted(role.getId(), role.getName(), actor));
    }

    // ------------------------------------------------------------ accounts and assignments

    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID userId) {
        return toResponse(findAccount(userId));
    }

    @Transactional
    public AssignmentResponse assignRole(UUID userId, UUID roleId, String departmentScope, UUID actor) {
        Account account = findAccount(userId);
        Role role = findRole(roleId);
        return toResponse(assign(account, role, departmentScope, actor, false));
    }

    /**
     * Used by administrators and by {@link AccountProvisioningService} ({@code initial}: roles requested
     * at registration; actor = the administrator who registered the user, {@code null} for the bootstrap).
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    RoleAssignment assign(Account account, Role role, String departmentScope, UUID actor, boolean initial) {
        if (assignments.existsSame(account.getId(), role.getId(), departmentScope)) {
            throw ApiException.conflict("The user already holds this role with this scope.");
        }
        RoleAssignment assignment = assignments.save(
                new RoleAssignment(account.getId(), role, departmentScope, actor, clock.instant()));
        outbox.append(Topics.IDENTITY_EVENTS, account.getId(), IdentityEvents.ROLE_ASSIGNED,
                new IdentityEvents.RoleAssigned(account.getId(), assignment.getId(), role.getId(), role.getName(),
                        scopeOf(assignment), actor, initial));
        return assignment;
    }

    @Transactional
    public void revokeAssignment(UUID userId, UUID assignmentId, UUID actor) {
        AdminLockoutGuard.Check check = lockoutGuard.begin();
        RoleAssignment assignment = assignments.findByIdAndAccountId(assignmentId, userId)
                .orElseThrow(() -> ApiException.notFound("Role assignment not found."));
        assignments.delete(assignment);
        check.verify();
        outbox.append(Topics.IDENTITY_EVENTS, userId, IdentityEvents.ROLE_REVOKED,
                new IdentityEvents.RoleRevoked(userId, assignment.getId(), assignment.getRole().getId(),
                        assignment.getRole().getName(), scopeOf(assignment), actor));
    }

    /** Blocks sign-in and revokes every refresh token (README §7.4 step 5). */
    @Transactional
    public AccountResponse deactivate(UUID userId, UUID actor) {
        AdminLockoutGuard.Check check = lockoutGuard.begin();
        Account account = findAccount(userId);
        if (account.getStatus() == AccountStatus.DEACTIVATED) {
            throw ApiException.conflict("The account is already deactivated.");
        }
        Instant now = clock.instant();
        account.deactivate(now);
        check.verify();
        refreshTokens.revokeAllOfAccount(userId, now);
        outbox.append(Topics.IDENTITY_EVENTS, userId, IdentityEvents.ACCOUNT_DEACTIVATED,
                new IdentityEvents.AccountDeactivated(userId, actor, now));
        return toResponse(findAccount(userId));
    }

    @Transactional
    public AccountResponse reactivate(UUID userId, UUID actor) {
        Account account = findAccount(userId);
        if (account.getStatus() != AccountStatus.DEACTIVATED) {
            throw ApiException.conflict("The account is not deactivated.");
        }
        account.reactivate(credentials.existsById(userId));
        outbox.append(Topics.IDENTITY_EVENTS, userId, IdentityEvents.ACCOUNT_REACTIVATED,
                new IdentityEvents.AccountReactivated(userId, account.getStatus().name(), actor));
        if (account.getStatus() == AccountStatus.PENDING_ACTIVATION) {
            activation.issueLink(account);
        }
        return toResponse(account);
    }

    /** Sends a new activation link; previous links stop working. */
    @Transactional
    public void resendActivationLink(UUID userId) {
        Account account = findAccount(userId);
        if (account.getStatus() != AccountStatus.PENDING_ACTIVATION) {
            throw ApiException.conflict("Only accounts waiting for activation can receive an activation link.");
        }
        activation.issueLink(account);
    }

    // ------------------------------------------------------------ helpers

    private Role findRole(UUID roleId) {
        return roles.findWithPermissionsById(roleId).orElseThrow(() -> ApiException.notFound("Role not found."));
    }

    private Account findAccount(UUID userId) {
        return accounts.findById(userId).orElseThrow(() -> ApiException.notFound("Account not found."));
    }

    private Set<Permission> resolvePermissions(Set<String> codes) {
        List<Permission> found = permissions.findAllById(codes);
        if (found.size() != codes.size()) {
            Set<String> unknown = new TreeSet<>(codes);
            found.forEach(p -> unknown.remove(p.getCode()));
            throw ApiException.badRequest("Unknown permission(s): " + String.join(", ", unknown)
                    + ". Permissions come from the catalogue and cannot be created.");
        }
        return new HashSet<>(found);
    }

    private AccountResponse toResponse(Account account) {
        List<AssignmentResponse> held = assignments.findAllWithRoleByAccountId(account.getId()).stream()
                .map(AccessAdminService::toResponse)
                .toList();
        return new AccountResponse(account.getId(), account.getEmail(), account.getStatus().name(),
                account.getCreatedAt(), account.getActivatedAt(), account.getDeactivatedAt(), held);
    }

    static RoleResponse toResponse(Role role) {
        return new RoleResponse(role.getId(), role.getName(), role.getDescription(), sorted(role.permissionCodes()),
                role.getCreatedAt(), role.getUpdatedAt());
    }

    static AssignmentResponse toResponse(RoleAssignment assignment) {
        ScopeResponse scope = assignment.getScopeType() == null ? null
                : new ScopeResponse(assignment.getScopeType(), assignment.getScopeValue());
        return new AssignmentResponse(assignment.getId(), assignment.getRole().getId(),
                assignment.getRole().getName(), scope, assignment.getAssignedAt(), assignment.getAssignedBy());
    }

    private static IdentityEvents.Scope scopeOf(RoleAssignment assignment) {
        return assignment.getScopeType() == null ? null
                : new IdentityEvents.Scope(assignment.getScopeType(), assignment.getScopeValue());
    }

    private static List<String> sorted(Set<String> values) {
        return values.stream().sorted(Comparator.naturalOrder()).toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
