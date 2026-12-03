package com.pfaPrjt.services.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Reference data (seeded by migrations). Its code is also a role-assignment scope value. */
@Entity
@Table(name = "department")
public class Department {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    protected Department() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }
}
