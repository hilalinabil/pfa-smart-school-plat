package com.pfaPrjt.services.assistant.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.assistant.entity.ChatMessage;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    List<ChatMessage> findByConversationIdOrderBySeq(UUID conversationId);

    /** Newest first; reverse for chronological order. */
    List<ChatMessage> findByConversationIdOrderBySeqDesc(UUID conversationId, Pageable pageable);
}
