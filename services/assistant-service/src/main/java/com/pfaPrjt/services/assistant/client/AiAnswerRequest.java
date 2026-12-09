package com.pfaPrjt.services.assistant.client;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Body of {@code POST /internal/v1/answers} (contracts/openapi/ai-service.yaml, AnswerRequest). */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record AiAnswerRequest(String question, List<HistoryItem> history, List<String> categoryCodes) {

    /** @param role {@code user} or {@code assistant} */
    public record HistoryItem(String role, String content) {
    }
}
