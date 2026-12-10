package com.pfaPrjt.services.audit.event;

import java.util.Map;

/**
 * Audited topics and what their message key identifies. {@code notification.commands} is not
 * audited: its commands carry one-time secrets. {@code document.processing.results} is system
 * activity (indexing), already visible in the document status.
 */
public final class Topics {

    public static final String IDENTITY_EVENTS = "identity.events";
    public static final String USER_EVENTS = "user.events";
    public static final String DOCUMENT_EVENTS = "document.events";
    public static final String REQUEST_EVENTS = "request.events";
    public static final String ASSISTANT_EVENTS = "assistant.events";

    /** Subject type of the message key, per topic ({@code identity.events}: see SubjectTypes). */
    static final Map<String, String> SUBJECT_TYPES = Map.of(
            USER_EVENTS, "USER",
            DOCUMENT_EVENTS, "DOCUMENT",
            REQUEST_EVENTS, "REQUEST",
            ASSISTANT_EVENTS, "CONVERSATION");

    public static String deadLetter(String topic) {
        return topic + ".audit-service.dlt";
    }

    private Topics() {
    }
}
