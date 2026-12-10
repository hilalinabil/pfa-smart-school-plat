package com.pfaPrjt.services.notification.event;

/** Kafka topics consumed by this service (created by infrastructure/kafka/create-topics.sh). */
public final class Topics {

    public static final String NOTIFICATION_COMMANDS = "notification.commands";
    public static final String IDENTITY_EVENTS = "identity.events";
    public static final String DOCUMENT_EVENTS = "document.events";
    public static final String PROCESSING_RESULTS = "document.processing.results";
    public static final String REQUEST_EVENTS = "request.events";

    /** Dead-letter topic of a consumed topic: {@code <topic>.notification-service.dlt}. */
    public static String deadLetter(String topic) {
        return topic + ".notification-service.dlt";
    }

    private Topics() {
    }
}
