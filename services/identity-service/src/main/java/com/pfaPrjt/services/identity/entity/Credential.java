package com.pfaPrjt.services.identity.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Password hash of an account (DelegatingPasswordEncoder format, BCrypt by default). */
@Entity
@Table(name = "credential")
public class Credential {

    @Id
    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Failed sign-ins since the last successful one. */
    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    /** Sign-in is refused until this time, even with the right password. */
    @Column(name = "locked_until")
    private Instant lockedUntil;

    protected Credential() {
    }

    public Credential(UUID accountId, String passwordHash, Instant now) {
        this.accountId = accountId;
        this.passwordHash = passwordHash;
        this.updatedAt = now;
    }

    public void changePassword(String passwordHash, Instant now) {
        this.passwordHash = passwordHash;
        this.updatedAt = now;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Counts a failed sign-in and returns the new total. */
    public int recordFailedAttempt() {
        return ++failedAttempts;
    }

    public void lockUntil(Instant until) {
        this.lockedUntil = until;
    }

    public void recordSuccessfulSignIn() {
        this.failedAttempts = 0;
        this.lockedUntil = null;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}
