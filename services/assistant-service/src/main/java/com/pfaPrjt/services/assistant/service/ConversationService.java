package com.pfaPrjt.services.assistant.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.pfaPrjt.services.assistant.dto.AssistantDtos.CitationResponse;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.ConversationDetail;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.ConversationSummary;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.MessageResponse;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.PageResponse;
import com.pfaPrjt.services.assistant.entity.ChatMessage;
import com.pfaPrjt.services.assistant.entity.Conversation;
import com.pfaPrjt.services.assistant.entity.MessageCitation;
import com.pfaPrjt.services.assistant.entity.MessageRole;
import com.pfaPrjt.services.assistant.error.ApiException;
import com.pfaPrjt.services.assistant.repository.ChatMessageRepository;
import com.pfaPrjt.services.assistant.repository.ConversationRepository;
import com.pfaPrjt.services.assistant.repository.MessageCitationRepository;

/**
 * Conversations of the calling user. Every lookup includes the owner: another user's conversation
 * answers 404, so its existence is not revealed (README §7.2 step 2).
 */
@Service
public class ConversationService {

    private final ConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final MessageCitationRepository citations;
    private final Clock clock;

    public ConversationService(ConversationRepository conversations, ChatMessageRepository messages,
            MessageCitationRepository citations, Clock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.citations = citations;
        this.clock = clock;
    }

    @Transactional
    public ConversationSummary create(UUID ownerId, String title) {
        String cleaned = StringUtils.hasText(title) ? title.strip() : null;
        return summary(conversations.save(new Conversation(ownerId, cleaned, clock.instant())));
    }

    @Transactional(readOnly = true)
    public PageResponse<ConversationSummary> list(UUID ownerId, Pageable pageable) {
        Page<Conversation> page = conversations.findByOwnerIdOrderByUpdatedAtDesc(ownerId, pageable);
        return new PageResponse<>(page.map(ConversationService::summary).getContent(), page.getNumber(),
                page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public ConversationDetail get(UUID ownerId, UUID id) {
        Conversation conversation = owned(ownerId, id);
        List<ChatMessage> all = messages.findByConversationIdOrderBySeq(id);
        List<MessageResponse> responses = toResponses(all, citations);
        return new ConversationDetail(conversation.getId(), conversation.getTitle(), conversation.getMessageCount(),
                conversation.getCreatedAt(), conversation.getUpdatedAt(), responses);
    }

    @Transactional
    public ConversationSummary rename(UUID ownerId, UUID id, String title) {
        Conversation conversation = owned(ownerId, id);
        conversation.rename(title.strip(), clock.instant());
        return summary(conversation);
    }

    /** Deletes the conversation with its messages and citations (ON DELETE CASCADE). */
    @Transactional
    public void delete(UUID ownerId, UUID id) {
        conversations.delete(owned(ownerId, id));
    }

    Conversation owned(UUID ownerId, UUID id) {
        return conversations.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> ApiException.notFound("Conversation not found."));
    }

    static ConversationSummary summary(Conversation c) {
        return new ConversationSummary(c.getId(), c.getTitle(), c.getMessageCount(), c.getCreatedAt(),
                c.getUpdatedAt());
    }

    /** Messages with their citations, loaded in one query. */
    static List<MessageResponse> toResponses(List<ChatMessage> list, MessageCitationRepository citations) {
        List<UUID> answerIds = list.stream().filter(m -> m.getRole() == MessageRole.ASSISTANT)
                .map(ChatMessage::getId).toList();
        Map<UUID, List<CitationResponse>> byMessage = new LinkedHashMap<>();
        if (!answerIds.isEmpty()) {
            for (MessageCitation c : citations.findByMessageIdInOrderByCitationIndex(answerIds)) {
                byMessage.computeIfAbsent(c.getMessageId(), k -> new ArrayList<>()).add(citation(c));
            }
        }
        return list.stream().map(m -> message(m, byMessage.getOrDefault(m.getId(), List.of()))).toList();
    }

    static MessageResponse message(ChatMessage m, List<CitationResponse> cited) {
        boolean answer = m.getRole() == MessageRole.ASSISTANT;
        return new MessageResponse(m.getId(), m.getSeq(), m.getRole(), m.getContent(), m.getAnswerStatus(),
                m.getModel(), m.getLatencyMs(), m.getCreatedAt(), answer ? cited : null);
    }

    static CitationResponse citation(MessageCitation c) {
        return new CitationResponse(c.getCitationIndex(), c.getDocumentId(), c.getVersionNumber(), c.getTitle(),
                c.getFilename(), c.getPageNumber(), c.getExcerpt(), c.getScore());
    }
}
