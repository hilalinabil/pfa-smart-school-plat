package com.pfaPrjt.services.identity.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.identity.entity.Permission;

public interface PermissionRepository extends JpaRepository<Permission, String> {

    List<Permission> findAllByOrderByCodeAsc();
}
