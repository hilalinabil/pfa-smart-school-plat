package com.pfaPrjt.services.assistant.client;

/** The AI Service could not give an answer. {@link Reason} decides what the user is told. */
public class AiServiceException extends RuntimeException {

    public enum Reason {
        /** AI Service, embedding runtime or language model unreachable / not ready. */
        UNAVAILABLE,
        /** No answer within {@code assistant.ai.timeout} (or the AI Service's own LLM timeout). */
        TIMEOUT,
        /** The forwarded token may not read any document. */
        FORBIDDEN,
        /** Anything else: unexpected status or malformed response. */
        FAILED
    }

    private final Reason reason;

    public AiServiceException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
