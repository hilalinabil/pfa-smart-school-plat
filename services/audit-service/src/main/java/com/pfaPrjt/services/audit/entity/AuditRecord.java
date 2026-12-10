package com.pfaPrjt.services.audit.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One audited event. Immutable: inserted once, never updated (the table refuses it too). */
@Entity
@Immutable
@Table(name = "audit_log")
public class AuditRecord {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "event_version", nullable = false)
    private int eventVersion;

    @Column(name = "source_topic", nullable = false)
    private String sourceTopic;

    private String producer;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "subject_type", nullable = false)
    private String subjectType;

    @Column(name = "subject_id")
    private String subjectId;

    @Column(name = "department_code")
    private String departmentCode;

    @Column(name = "correlation_id")
    private String correlationId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String details;

    protected AuditRecord() {
    }

    public AuditRecord(UUID eventId, String eventType, int eventVersion, String sourceTopic, String producer,
            UUID actorId, String subjectType, String subjectId, String departmentCode, String correlationId,
            Instant occurredAt, Instant recordedAt, String details) {
        this.id = UUID.randomUUID();
        this.eventId = eventId;
        this.eventType = eventType;
        this.eventVersion = eventVersion;
        this.sourceTopic = sourceTopic;
        this.producer = producer;
        this.actorId = actorId;
        this.subjectType = subjectType;
        this.subjectId = subjectId;
        this.departmentCode = departmentCode;
        this.correlationId = correlationId;
        this.occurredAt = occurredAt;
        this.recordedAt = recordedAt;
        this.details = details;
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public int getEventVersion() { return eventVersion; }
    public String getSourceTopic() { return sourceTopic; }
    public String getProducer() { return producer; }
    public UUID getActorId() { return actorId; }
    public String getSubjectType() { return subjectType; }
    public String getSubjectId() { return subjectId; }
    public String getDepartmentCode() { return departmentCode; }
    public String getCorrelationId() { return correlationId; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getRecordedAt() { return recordedAt; }
    public String getDetails() { return details; }
}
