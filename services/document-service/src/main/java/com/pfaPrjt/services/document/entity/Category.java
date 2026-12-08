package com.pfaPrjt.services.document.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A document category (e.g. "Règlements"). The code is stable and used in URLs and events. */
@Entity
@Table(name = "category")
public class Category {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private UUID createdBy;

    protected Category() {
    }

    public Category(String code, String name, String description, UUID createdBy, Instant now) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.createdBy = createdBy;
        this.createdAt = now;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }
}
