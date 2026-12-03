package com.pfaPrjt.services.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One action on one type of resource, e.g. {@code request:process}. Read-only: seeded by migrations. */
@Entity
@Table(name = "permission")
public class Permission {

    @Id
    private String code;

    @Column(name = "owning_service", nullable = false)
    private String owningService;

    @Column(nullable = false)
    private String description;

    protected Permission() {
    }

    public String getCode() {
        return code;
    }

    public String getOwningService() {
        return owningService;
    }

    public String getDescription() {
        return description;
    }
}
