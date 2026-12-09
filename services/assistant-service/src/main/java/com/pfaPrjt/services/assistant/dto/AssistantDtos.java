package com.pfaPrjt.services.assistant.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pfaPrjt.services.assistant.entity.AnswerStatus;
import com.pfaPrjt.services.assistant.entity.MessageRole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response bodies of /api/v1/assistant (contracts/openapi/assistant-service.yaml). */
public final class AssistantDtos {

    private AssistantDtos() {
    }

    /** @param title optional; without one, the first question becomes the title */
    public record CreateConversationRequest(@Size(max = 200) String title) {
    }

    public record RenameConversationRequest(@NotBlank @Size(max = 200) String title) {
    }

    /**
     * @param categoryCodes optional: only search documents of these categories. Access rights are
     *                      never taken from the body: the AI Service reads them from the token.
     */
    public record AskRequest(
            @NotBlank @Size(max = 2000) String question,
            @Size(max = 20) List<@Pattern(regexp = "^[a-z0-9][a-z0-9_-]{0,99}$") String> categoryCodes) {
    }

    public record ConversationSummary(UUID id, String title, int messageCount, Instant createdAt,
            Instant updatedAt) {
    }

    public record ConversationDetail(UUID id, String title, int messageCount, Instant createdAt, Instant updatedAt,
            List<MessageResponse> messages) {
    }

    /** {@code answerStatus}, {@code model}, {@code latencyMs} and {@code citations} only on assistant messages. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MessageResponse(UUID id, int seq, MessageRole role, String content, AnswerStatus answerStatus,
            String model, Integer latencyMs, Instant createdAt, List<CitationResponse> citations) {
    }

    /** A cited source; {@code index} is the {@code [n]} used in the answer text. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CitationResponse(int index, UUID documentId, int versionNumber, String title, String filename,
            Integer pageNumber, String excerpt, double score) {
    }

    /** One question and its answer, as stored. */
    public record ExchangeResponse(UUID conversationId, String conversationTitle, MessageResponse question,
            MessageResponse answer) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
