package com.pfaPrjt.services.notification.entity;

/** Kinds of in-app notifications; each can be switched off by its recipient. */
public enum NotificationCategory {
    /** Your account: activated, role assigned or revoked. */
    ACCOUNT,
    /** A document you uploaded was indexed for the assistant, or could not be. */
    DOCUMENT_INDEXING,
    /** Your administrative requests (status, replies), or requests assigned to you. */
    REQUEST
}
