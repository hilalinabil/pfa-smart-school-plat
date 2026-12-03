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

    public UUID getAccountId() {
        return accountId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}
