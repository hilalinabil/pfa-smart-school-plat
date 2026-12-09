package com.pfaPrjt.services.assistant.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.pfaPrjt.services.assistant.client.AiAnswer;
import com.pfaPrjt.services.assistant.client.AiAnswerRequest;
import com.pfaPrjt.services.assistant.client.AiAnswerRequest.HistoryItem;
import com.pfaPrjt.services.assistant.client.AiServiceClient;
import com.pfaPrjt.services.assistant.client.AiServiceException;
import com.pfaPrjt.services.assistant.config.AssistantProperties;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.AskRequest;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.CitationResponse;
import com.pfaPrjt.services.assistant.dto.AssistantDtos.ExchangeResponse;
import com.pfaPrjt.services.assistant.entity.AnswerStatus;
import com.pfaPrjt.services.assistant.entity.ChatMessage;
import com.pfaPrjt.services.assistant.entity.Conversation;
import com.pfaPrjt.services.assistant.entity.MessageCitation;
import com.pfaPrjt.services.assistant.entity.MessageRole;
import com.pfaPrjt.services.assistant.error.ApiException;
import com.pfaPrjt.services.assistant.event.AssistantEvents;
import com.pfaPrjt.services.assistant.event.OutboxWriter;
import com.pfaPrjt.services.assistant.event.Topics;
import com.pfaPrjt.services.assistant.repository.ChatMessageRepository;
import com.pfaPrjt.services.assistant.repository.MessageCitationRepository;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Question answering (README §7.2), in three steps so no database connection is held while the
 * language model writes:
 * <ol>
 * <li>read transaction: check ownership and the message limit, load the recent history;</li>
 * <li>call the AI Service with the user's token (bounded by {@code assistant.ai.timeout});</li>
 * <li>write transaction: store question, answer and citations, and the
 * {@code AssistantQuestionAnswered} event (outbox), all or nothing.</li>
 * </ol>
 * If the AI Service fails nothing is stored: the user gets a clear error and can ask again.
 */
@Service
public class QuestionService {

    private static final Logger log = LoggerFactory.getLogger(QuestionService.class);
    /** AI Service contract: history items are at most 8000 characters. */
    private static final int HISTORY_ITEM_MAX = 8000;
    /** Two questions in the same conversation at once: retry the write, the answer is still valid. */
    private static final int WRITE_ATTEMPTS = 3;

    private final ConversationService conversations;
    private final ChatMessageRepository messages;
    private final MessageCitationRepository citations;
    private final AiServiceClient ai;
    private final OutboxWriter outbox;
    private final TransactionTemplate transactions;
    private final TransactionTemplate readOnly;
    private final AssistantProperties properties;
    private final MeterRegistry meters;
    private final Clock clock;

    public QuestionService(ConversationService conversations, ChatMessageRepository messages,
            MessageCitationRepository citations, AiServiceClient ai, OutboxWriter outbox,
            TransactionTemplate transactions, AssistantProperties properties, MeterRegistry meters, Clock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.citations = citations;
        this.ai = ai;
        this.outbox = outbox;
        this.transactions = transactions;
        this.readOnly = new TransactionTemplate(transactions.getTransactionManager());
        this.readOnly.setReadOnly(true);
        this.properties = properties;
        this.meters = meters;
        this.clock = clock;
    }

    public ExchangeResponse ask(UUID ownerId, String bearerToken, UUID conversationId, AskRequest request) {
        String question = request.question().strip();
        List<HistoryItem> history = readOnly.execute(status -> {
            checkRoom(conversations.owned(ownerId, conversationId));
            return history(conversationId);
        });

        Instant started = clock.instant();
        AiAnswer answer;
        try {
            answer = ai.answer(bearerToken, new AiAnswerRequest(question, history,
                    request.categoryCodes() == null ? List.of() : request.categoryCodes()));
        } catch (AiServiceException e) {
            meters.counter("assistant.questions", "outcome", e.getReason().name().toLowerCase()).increment();
            throw toApiError(e);
        }
        int latencyMs = (int) Math.min(Integer.MAX_VALUE, Duration.between(started, clock.instant()).toMillis());

        for (int attempt = 1;; attempt++) {
            try {
                ExchangeResponse stored = transactions.execute(
                        status -> store(ownerId, conversationId, question, answer, latencyMs));
                meters.counter("assistant.questions", "outcome", answer.status().toLowerCase()).increment();
                return stored;
            } catch (ObjectOptimisticLockingFailureException e) {
                if (attempt == WRITE_ATTEMPTS) {
                    throw e;
                }
                log.info("Conversation {} changed while answering; storing again (attempt {})", conversationId,
                        attempt + 1);
            }
        }
    }

    private ExchangeResponse store(UUID ownerId, UUID conversationId, String question, AiAnswer answer,
            int latencyMs) {
        Conversation conversation = conversations.owned(ownerId, conversationId);
        checkRoom(conversation);
        Instant now = clock.instant();
        int seq = conversation.appendExchange(question, now);

        ChatMessage asked = messages.save(ChatMessage.question(conversationId, seq, question, now));
        ChatMessage answered = messages.save(ChatMessage.answer(conversationId, seq + 1, answer.answer(),
                AnswerStatus.valueOf(answer.status()), answer.model(), latencyMs, now));

        List<MessageCitation> cited = new ArrayList<>();
        for (AiAnswer.Citation c : answer.citationsOrEmpty()) {
            cited.add(new MessageCitation(answered.getId(), c.index(), c.chunkId(), c.documentId(),
                    c.versionNumber(), c.title(), c.filename(), c.pageNumber(), c.excerpt(), c.score()));
        }
        citations.saveAll(cited);

        outbox.append(Topics.ASSISTANT_EVENTS, conversationId, AssistantEvents.QUESTION_ANSWERED,
                new AssistantEvents.QuestionAnswered(conversationId, asked.getId(), answered.getId(), ownerId,
                        answer.status(), answer.model(), latencyMs, cited.size(),
                        cited.stream().map(MessageCitation::getDocumentId).distinct().toList(), now));

        List<CitationResponse> citationResponses = cited.stream().map(ConversationService::citation).toList();
        return new ExchangeResponse(conversationId, conversation.getTitle(),
                ConversationService.message(asked, List.of()),
                ConversationService.message(answered, citationResponses));
    }

    private void checkRoom(Conversation conversation) {
        if (conversation.getMessageCount() + 2 > properties.conversation().maxMessages()) {
            throw ApiException.conflict("This conversation is full. Start a new conversation.");
        }
    }

    /** The last {@code history-messages} messages, oldest first, in the AI Service format. */
    private List<HistoryItem> history(UUID conversationId) {
        int size = properties.conversation().historyMessages();
        if (size == 0) {
            return List.of();
        }
        List<ChatMessage> newestFirst = messages.findByConversationIdOrderBySeqDesc(conversationId,
                PageRequest.of(0, size));
        List<HistoryItem> items = new ArrayList<>(newestFirst.size());
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            ChatMessage m = newestFirst.get(i);
            String content = m.getContent().length() <= HISTORY_ITEM_MAX ? m.getContent()
                    : m.getContent().substring(0, HISTORY_ITEM_MAX);
            items.add(new HistoryItem(m.getRole() == MessageRole.USER ? "user" : "assistant", content));
        }
        return items;
    }

    private static ApiException toApiError(AiServiceException e) {
        return switch (e.getReason()) {
            case UNAVAILABLE -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The assistant is temporarily unavailable. Please try again in a moment.");
            case TIMEOUT -> new ApiException(HttpStatus.GATEWAY_TIMEOUT,
                    "The assistant took too long to answer. Please try again.");
            case FORBIDDEN -> ApiException.forbidden("You do not have permission to read university documents.");
            case FAILED -> new ApiException(HttpStatus.BAD_GATEWAY,
                    "The assistant could not answer. Please try again later.");
        };
    }
}
