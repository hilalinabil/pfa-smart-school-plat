package com.pfaPrjt.services.identity.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A user holding a role, optionally limited to a scope value (README §8.1). */
@Entity
@Table(name = "role_assignment")
public class RoleAssignment {

    /** The only scope type used so far. */
    public static final String SCOPE_DEPARTMENT = "department";

    @Id
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id")
    private Role role;

    @Column(name = "scope_type")
    private String scopeType;

    @Column(name = "scope_value")
    private String scopeValue;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "assigned_by")
    private UUID assignedBy;

    protected RoleAssignment() {
    }

    /**
     * @param departmentScope department code limiting the assignment, or {@code null} for a global one
     * @param assignedBy      administrator who made the assignment, {@code null} when made by the system
     */
    public RoleAssignment(UUID accountId, Role role, String departmentScope, UUID assignedBy, Instant now) {
        this.id = UUID.randomUUID();
        this.accountId = accountId;
        this.role = role;
        this.scopeType = departmentScope != null ? SCOPE_DEPARTMENT : null;
        this.scopeValue = departmentScope;
        this.assignedBy = assignedBy;
        this.assignedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public Role getRole() {
        return role;
    }

    public String getScopeType() {
        return scopeType;
    }

    public String getScopeValue() {
        return scopeValue;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public UUID getAssignedBy() {
        return assignedBy;
    }
}
