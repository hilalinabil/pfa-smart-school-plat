package com.pfaPrjt.services.assistant.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Payloads published on {@code assistant.events} (contracts/events/assistant.events.md). */
public final class AssistantEvents {

    public static final String QUESTION_ANSWERED = "AssistantQuestionAnswered";

    private AssistantEvents() {
    }

    /**
     * For reporting and audit. Carries no question or answer text: conversations are private
     * to their owner.
     */
    public record QuestionAnswered(UUID conversationId, UUID questionMessageId, UUID answerMessageId, UUID userId,
            String answerStatus, String model, int latencyMs, int citationCount, List<UUID> citedDocumentIds,
            Instant answeredAt) {
    }
}
