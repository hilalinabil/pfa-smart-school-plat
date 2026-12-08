package com.pfaPrjt.services.user.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A person of the university. Its ID is the user ID used by every service. */
@Entity
@Table(name = "user_profile")
public class UserProfile {

    @Id
    private UUID id;

    /** Institutional email, also the sign-in identifier. Immutable after registration. */
    @Column(nullable = false, updatable = false)
    private String email;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(name = "user_type", nullable = false)
    private UserType userType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_code")
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "programme_code")
    private Programme programme;

    @Column(name = "staff_unit")
    private String staffUnit;

    @Column(name = "student_number")
    private String studentNumber;

    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false)
    private AccountStatus accountStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected UserProfile() {
    }

    public UserProfile(String email, Organisation organisation, PersonalData personal, UUID createdBy, Instant now) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.accountStatus = AccountStatus.PENDING_ACTIVATION;
        this.createdAt = now;
        this.createdBy = createdBy;
        apply(organisation, personal, now);
    }

    /** Administrator update of everything except the email. */
    public void apply(Organisation organisation, PersonalData personal, Instant now) {
        this.firstName = personal.firstName();
        this.lastName = personal.lastName();
        this.phone = personal.phone();
        this.userType = organisation.userType();
        this.department = organisation.department();
        this.programme = organisation.programme();
        this.staffUnit = organisation.staffUnit();
        this.studentNumber = organisation.studentNumber();
        this.updatedAt = now;
    }

    /** Self-service update: only personal contact data. */
    public void updateContact(String phone, Instant now) {
        this.phone = phone;
        this.updatedAt = now;
    }

    public void changeAccountStatus(AccountStatus status) {
        this.accountStatus = status;
    }

    /** Organisational attributes, set by administrators. */
    public record Organisation(UserType userType, Department department, Programme programme, String staffUnit,
            String studentNumber) {
    }

    public record PersonalData(String firstName, String lastName, String phone) {
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public UserType getUserType() {
        return userType;
    }

    public Department getDepartment() {
        return department;
    }

    public Programme getProgramme() {
        return programme;
    }

    public String getStaffUnit() {
        return staffUnit;
    }

    public String getStudentNumber() {
        return studentNumber;
    }

    public String getPhone() {
        return phone;
    }

    public AccountStatus getAccountStatus() {
        return accountStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
