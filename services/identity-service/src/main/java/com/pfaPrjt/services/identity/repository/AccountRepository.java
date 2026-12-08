package com.pfaPrjt.services.identity.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.identity.entity.Account;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    @Query("select a from Account a where lower(a.email) = lower(:email)")
    Optional<Account> findByEmailIgnoreCase(String email);

    /**
     * Number of ACTIVE accounts holding a permission through at least one role assignment.
     * Used by the "never lock administrators out" safeguard (README §8).
     */
    @Query(value = """
            select count(distinct a.id)
            from account a
            join role_assignment ra on ra.account_id = a.id
            join role_permission rp on rp.role_id = ra.role_id
            where a.status = 'ACTIVE' and rp.permission_code = :permission
            """, nativeQuery = true)
    long countActiveHolders(String permission);
}
