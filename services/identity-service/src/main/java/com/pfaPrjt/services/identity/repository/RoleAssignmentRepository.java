package com.pfaPrjt.services.identity.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.identity.entity.RoleAssignment;

public interface RoleAssignmentRepository extends JpaRepository<RoleAssignment, UUID> {

    /** Assignments with their roles and permissions: everything needed to build an access token. */
    @EntityGraph(attributePaths = {"role", "role.permissions"})
    @Query("select ra from RoleAssignment ra where ra.accountId = :accountId order by ra.assignedAt")
    List<RoleAssignment> findAllWithRoleByAccountId(UUID accountId);

    @EntityGraph(attributePaths = "role")
    Optional<RoleAssignment> findByIdAndAccountId(UUID id, UUID accountId);

    @Query("""
            select count(ra) > 0 from RoleAssignment ra
            where ra.accountId = :accountId and ra.role.id = :roleId
              and ((:scopeValue is null and ra.scopeValue is null) or ra.scopeValue = :scopeValue)
            """)
    boolean existsSame(UUID accountId, UUID roleId, String scopeValue);

    long countByRoleId(UUID roleId);
}
