package com.pfaPrjt.services.document.entity;

/** Logical deletion: a DELETED document is hidden everywhere but its rows and files are kept. */
public enum DocumentStatus {
    ACTIVE,
    DELETED
}
