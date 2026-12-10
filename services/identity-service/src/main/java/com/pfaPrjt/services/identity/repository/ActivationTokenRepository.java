package com.pfaPrjt.services.identity.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.identity.entity.ActivationToken;

import jakarta.persistence.LockModeType;

public interface ActivationTokenRepository extends JpaRepository<ActivationToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from ActivationToken t where t.tokenHash = :tokenHash and t.purpose = :purpose")
    Optional<ActivationToken> findByTokenHashForUpdate(String tokenHash, ActivationToken.Purpose purpose);

    /** A new link replaces the previous ones of the same purpose. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ActivationToken t set t.usedAt = :now where t.accountId = :accountId and t.purpose = :purpose"
            + " and t.usedAt is null")
    int invalidateAllOfAccount(UUID accountId, ActivationToken.Purpose purpose, Instant now);

    /** Was a link of this purpose created for the account after {@code since} (request throttling)? */
    boolean existsByAccountIdAndPurposeAndCreatedAtAfter(UUID accountId, ActivationToken.Purpose purpose,
            Instant since);

    /** Links that expired or were used before the given time; they can never be used again. */
    @Modifying
    @Query("delete from ActivationToken t where t.expiresAt < :before or t.usedAt < :before")
    int deleteDeadBefore(Instant before);
}
