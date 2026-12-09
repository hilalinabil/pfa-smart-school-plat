package com.pfaPrjt.services.assistant.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.assistant.entity.Conversation;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    /** Ownership is part of the lookup: another user's conversation is simply "not found". */
    Optional<Conversation> findByIdAndOwnerId(UUID id, UUID ownerId);

    Page<Conversation> findByOwnerIdOrderByUpdatedAtDesc(UUID ownerId, Pageable pageable);

    @Query("select c.id from Conversation c where c.updatedAt < :before")
    List<UUID> findIdsInactiveSince(Instant before, Pageable pageable);
}
