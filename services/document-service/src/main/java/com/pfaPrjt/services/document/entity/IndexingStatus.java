package com.pfaPrjt.services.document.entity;

/** Whether the AI assistant can use the current version (set from document.processing.results). */
public enum IndexingStatus {
    PENDING,
    INDEXED,
    FAILED
}
