package com.pfaPrjt.services.identity.entity;

public enum AccountStatus {
    /** Created from UserRegistered; the user has not set a password yet. */
    PENDING_ACTIVATION,
    ACTIVE,
    /** Blocked by an administrator: cannot sign in, refresh tokens revoked. */
    DEACTIVATED
}
