package com.pfaPrjt.services.assistant.client;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Response of {@code POST /internal/v1/answers} (contracts/openapi/ai-service.yaml, AnswerResponse).
 * Tolerant reader: fields added later by the AI Service are ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AiAnswer(String status, String answer, List<Citation> citations, String model, String embeddingModel) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Citation(int index, UUID chunkId, UUID documentId, int versionNumber, String title,
            String filename, Integer pageNumber, String excerpt, double score) {
    }

    public List<Citation> citationsOrEmpty() {
        return citations == null ? List.of() : citations;
    }
}
