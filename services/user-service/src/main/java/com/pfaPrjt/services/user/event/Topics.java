package com.pfaPrjt.services.user.event;

/** Kafka topics used by this service (created by infrastructure/kafka/create-topics.sh). */
public final class Topics {

    /** Published by this service, keyed by userId. */
    public static final String USER_EVENTS = "user.events";

    /** Published by the Identity &amp; Access Service; consumed here for the account status copy. */
    public static final String IDENTITY_EVENTS = "identity.events";

    /** Messages of identity.events that this service failed to process after retries. */
    public static final String IDENTITY_EVENTS_DLT = "identity.events.user-service.dlt";

    private Topics() {
    }
}
