package com.pfaPrjt.services.request.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "request_type")
public class RequestType {

    @Id
    private String code;

    @Column(nullable = false)
    private String label;

    private String description;

    @Column(name = "handling_department")
    private String handlingDepartment;

    @Column(name = "requires_attachment", nullable = false)
    private boolean requiresAttachment;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RequestType() {
    }

    public RequestType(String code, Instant now) {
        this.code = code;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String label, String description, String handlingDepartment, boolean requiresAttachment,
            boolean active, int sortOrder, Instant now) {
        this.label = label;
        this.description = description;
        this.handlingDepartment = handlingDepartment;
        this.requiresAttachment = requiresAttachment;
        this.active = active;
        this.sortOrder = sortOrder;
        this.updatedAt = now;
    }

    public String getCode() { return code; }
    public String getLabel() { return label; }
    public String getDescription() { return description; }
    public String getHandlingDepartment() { return handlingDepartment; }
    public boolean isRequiresAttachment() { return requiresAttachment; }
    public boolean isActive() { return active; }
    public int getSortOrder() { return sortOrder; }
}
