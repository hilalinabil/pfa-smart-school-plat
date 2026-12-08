package com.pfaPrjt.services.identity.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.identity.entity.Credential;

import jakarta.persistence.LockModeType;

public interface CredentialRepository extends JpaRepository<Credential, UUID> {

    /** Locked, so concurrent failed sign-ins of one account are all counted. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Credential c where c.accountId = :accountId")
    Optional<Credential> findByIdForUpdate(UUID accountId);
}
