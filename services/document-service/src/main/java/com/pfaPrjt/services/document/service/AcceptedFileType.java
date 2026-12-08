package com.pfaPrjt.services.document.service;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** File types the Document Service accepts: those the Ingestion Worker can extract text from. */
public enum AcceptedFileType {

    PDF("application/pdf", ".pdf"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx"),
    TXT("text/plain", ".txt");

    private final String contentType;
    private final String extension;

    AcceptedFileType(String contentType, String extension) {
        this.contentType = contentType;
        this.extension = extension;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    public static Optional<AcceptedFileType> byFilename(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(type -> lower.endsWith(type.extension)).findFirst();
    }
}
