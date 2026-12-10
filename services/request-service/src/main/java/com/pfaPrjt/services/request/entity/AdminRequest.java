package com.pfaPrjt.services.request.entity;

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

/** An administrative request (README §4.4). Status changes go through {@code StatusWorkflow}. */
@Entity
@Table(name = "admin_request")
public class AdminRequest {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private String reference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "type_code", nullable = false, updatable = false)
    private RequestType type;

    @Column(name = "requester_id", nullable = false, updatable = false)
    private UUID requesterId;

    @Column(name = "department_code", updatable = false)
    private String departmentCode;

    @Column(nullable = false, updatable = false)
    private String subject;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RequestStatus status;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    private long version;

    protected AdminRequest() {
    }

    public AdminRequest(String reference, RequestType type, UUID requesterId, String departmentCode, String subject,
            String description, Instant now) {
        this.id = UUID.randomUUID();
        this.reference = reference;
        this.type = type;
        this.requesterId = requesterId;
        this.departmentCode = departmentCode;
        this.subject = subject;
        this.description = description;
        this.status = RequestStatus.SUBMITTED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void moveTo(RequestStatus next, Instant now) {
        this.status = next;
        this.updatedAt = now;
        this.closedAt = next.isFinal() ? now : null;
    }

    public void assignTo(UUID assignee, Instant now) {
        this.assigneeId = assignee;
        this.updatedAt = now;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getReference() { return reference; }
    public RequestType getType() { return type; }
    public UUID getRequesterId() { return requesterId; }
    public String getDepartmentCode() { return departmentCode; }
    public String getSubject() { return subject; }
    public String getDescription() { return description; }
    public RequestStatus getStatus() { return status; }
    public UUID getAssigneeId() { return assigneeId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getClosedAt() { return closedAt; }
}
