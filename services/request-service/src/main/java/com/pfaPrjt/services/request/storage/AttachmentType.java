package com.pfaPrjt.services.request.storage;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** File types accepted as request attachments: documents and scans people actually send. */
public enum AttachmentType {
    PDF("application/pdf", ".pdf"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx"),
    JPEG("image/jpeg", ".jpg", ".jpeg"),
    PNG("image/png", ".png");

    private final String contentType;
    private final String[] extensions;

    AttachmentType(String contentType, String... extensions) {
        this.contentType = contentType;
        this.extensions = extensions;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extensions[0];
    }

    public static Optional<AttachmentType> byFilename(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> Arrays.stream(type.extensions).anyMatch(lower::endsWith))
                .findFirst();
    }
}
