package com.pfaPrjt.services.identity.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.identity.entity.Role;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    @EntityGraph(attributePaths = "permissions")
    @Query("select r from Role r order by r.name")
    List<Role> findAllWithPermissions();

    @EntityGraph(attributePaths = "permissions")
    @Query("select r from Role r where r.id = :id")
    Optional<Role> findWithPermissionsById(UUID id);

    @Query("select count(r) > 0 from Role r where lower(r.name) = lower(:name) and (:excludedId is null or r.id <> :excludedId)")
    boolean existsByNameIgnoreCaseExcluding(String name, UUID excludedId);
}
