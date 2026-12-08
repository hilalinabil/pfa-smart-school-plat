package com.pfaPrjt.services.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A study programme of one department (reference data). */
@Entity
@Table(name = "programme")
public class Programme {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "department_code", nullable = false)
    private String departmentCode;

    protected Programme() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }
}
