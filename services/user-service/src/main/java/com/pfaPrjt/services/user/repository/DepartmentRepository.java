package com.pfaPrjt.services.user.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.user.entity.Department;

public interface DepartmentRepository extends JpaRepository<Department, String> {

    List<Department> findAllByOrderByNameAsc();
}
