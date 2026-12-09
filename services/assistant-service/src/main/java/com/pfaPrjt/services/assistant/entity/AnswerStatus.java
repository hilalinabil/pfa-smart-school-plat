package com.pfaPrjt.services.assistant.entity;

/** From the AI Service (contracts/openapi/ai-service.yaml, AnswerResponse.status). */
public enum AnswerStatus {
    /** Answered from the documents the user may read, with citations. */
    ANSWERED,
    /** Those documents do not contain the answer; the assistant said so instead of guessing. */
    NO_CONTEXT
}
