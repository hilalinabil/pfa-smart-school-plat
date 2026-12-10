package com.pfaPrjt.services.request.event;

/** Kafka topics of this service (created by infrastructure/kafka/create-topics.sh). */
public final class Topics {

    /** Published by this service, keyed by requestId (contracts/events/request.events.md). */
    public static final String REQUEST_EVENTS = "request.events";
    /** Consumed for the local user directory. */
    public static final String USER_EVENTS = "user.events";
    public static final String IDENTITY_EVENTS = "identity.events";

    /** Dead-letter topic of a consumed topic: {@code <topic>.request-service.dlt}. */
    public static String deadLetter(String topic) {
        return topic + ".request-service.dlt";
    }

    private Topics() {
    }
}
