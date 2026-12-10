package com.pfaPrjt.services.request.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Local copy of a user (from user.events / identity.events): names, type, department, status. */
@Entity
@Table(name = "user_directory")
public class DirectoryUser {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false)
    private String email;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(name = "user_type", nullable = false)
    private String userType;

    @Column(name = "department_code")
    private String departmentCode;

    @Column(name = "account_status", nullable = false)
    private String accountStatus;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DirectoryUser() {
    }

    public DirectoryUser(UUID userId, Instant now) {
        this.userId = userId;
        this.accountStatus = "PENDING_ACTIVATION";
        this.updatedAt = now;
    }

    public void updateProfile(String email, String firstName, String lastName, String userType, String departmentCode,
            Instant now) {
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.userType = userType;
        this.departmentCode = departmentCode;
        this.updatedAt = now;
    }

    public void updateStatus(String accountStatus, Instant now) {
        this.accountStatus = accountStatus;
        this.updatedAt = now;
    }

    public boolean isKnown() {
        return email != null;
    }

    public UUID getUserId() { return userId; }
    public String getEmail() { return email; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getUserType() { return userType; }
    public String getDepartmentCode() { return departmentCode; }
    public String getAccountStatus() { return accountStatus; }

    public String displayName() {
        return firstName + " " + lastName;
    }
}
