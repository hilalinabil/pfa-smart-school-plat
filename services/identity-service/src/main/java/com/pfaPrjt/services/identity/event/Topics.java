package com.pfaPrjt.services.identity.event;

/** Kafka topics used by this service (created by infrastructure/kafka/create-topics.sh). */
public final class Topics {

    /** Published by this service, keyed by userId (or roleId for role events). */
    public static final String IDENTITY_EVENTS = "identity.events";

    /** Commands for the Notification Service (activation links), keyed by userId. */
    public static final String NOTIFICATION_COMMANDS = "notification.commands";

    /** Published by the User Profile Service; consumed here for UserRegistered. */
    public static final String USER_EVENTS = "user.events";

    /** Messages of user.events that this service failed to process after retries. */
    public static final String USER_EVENTS_DLT = "user.events.identity-service.dlt";

    private Topics() {
    }
}
