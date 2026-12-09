package com.pfaPrjt.services.assistant.event;

/** Kafka topics used by this service (created by infrastructure/kafka/create-topics.sh). */
public final class Topics {

    /** Published by this service, keyed by conversationId (contracts/events/assistant.events.md). */
    public static final String ASSISTANT_EVENTS = "assistant.events";

    private Topics() {
    }
}
