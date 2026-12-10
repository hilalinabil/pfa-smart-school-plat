package com.pfaPrjt.services.request.entity;

/** Lifecycle of a request (README §4.4); the allowed moves are in {@code StatusWorkflow}. */
public enum RequestStatus {
    SUBMITTED, UNDER_REVIEW, NEED_MORE_INFORMATION, APPROVED, REJECTED, CLOSED, CANCELLED;

    /** Nothing can change any more: no transition, comment, attachment or assignment. */
    public boolean isFinal() {
        return this == REJECTED || this == CLOSED || this == CANCELLED;
    }
}
