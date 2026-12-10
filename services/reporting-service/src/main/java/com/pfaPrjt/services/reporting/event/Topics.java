package com.pfaPrjt.services.reporting.event;

/** Topics the read models are built from (README §5 "Kafka topics"). */
public final class Topics {

    public static final String IDENTITY_EVENTS = "identity.events";
    public static final String USER_EVENTS = "user.events";
    public static final String DOCUMENT_EVENTS = "document.events";
    public static final String DOCUMENT_RESULTS = "document.processing.results";
    public static final String REQUEST_EVENTS = "request.events";
    public static final String ASSISTANT_EVENTS = "assistant.events";

    public static String deadLetter(String topic) {
        return topic + ".reporting-service.dlt";
    }

    private Topics() {
    }
}
