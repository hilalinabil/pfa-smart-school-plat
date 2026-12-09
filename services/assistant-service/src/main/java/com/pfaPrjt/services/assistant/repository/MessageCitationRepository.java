package com.pfaPrjt.services.assistant.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.assistant.entity.MessageCitation;

public interface MessageCitationRepository extends JpaRepository<MessageCitation, UUID> {

    List<MessageCitation> findByMessageIdInOrderByCitationIndex(Collection<UUID> messageIds);
}
