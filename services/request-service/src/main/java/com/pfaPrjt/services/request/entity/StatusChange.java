package com.pfaPrjt.services.request.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Immutable
@Table(name = "request_status_history")
public class StatusChange {

    @Id
    private UUID id;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status")
    private RequestStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false)
    private RequestStatus toStatus;

    @Column(name = "changed_by", nullable = false)
    private UUID changedBy;

    private String reason;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected StatusChange() {
    }

    public StatusChange(UUID requestId, RequestStatus from, RequestStatus to, UUID changedBy, String reason,
            Instant now) {
        this.id = UUID.randomUUID();
        this.requestId = requestId;
        this.fromStatus = from;
        this.toStatus = to;
        this.changedBy = changedBy;
        this.reason = reason;
        this.changedAt = now;
    }

    public RequestStatus getFromStatus() { return fromStatus; }
    public RequestStatus getToStatus() { return toStatus; }
    public UUID getChangedBy() { return changedBy; }
    public String getReason() { return reason; }
    public Instant getChangedAt() { return changedAt; }
}
