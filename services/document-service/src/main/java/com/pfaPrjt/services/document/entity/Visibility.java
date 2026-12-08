package com.pfaPrjt.services.document.entity;

/** Who may read a document (README §8.1), together with its optional department. */
public enum Visibility {
    /** Any user with {@code document:read:public}. */
    PUBLIC,
    /** Users with {@code document:read:restricted} (and the document's department, if it has one). */
    RESTRICTED
}
