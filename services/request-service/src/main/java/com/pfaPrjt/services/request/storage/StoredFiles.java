package com.pfaPrjt.services.request.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.pfaPrjt.services.request.config.RequestProperties;
import com.pfaPrjt.services.request.error.ApiException;

/**
 * Validates an uploaded file (size, real type, extension), writes it to storage and deletes it
 * again if the surrounding transaction does not commit, so no orphan file is left behind.
 */
@Component
public class StoredFiles {

    private static final Logger log = LoggerFactory.getLogger(StoredFiles.class);
    private static final int MAX_NAME = 255;

    public record StoredFile(String storageKey, String filename, String contentType, long sizeBytes, String sha256) {
    }

    private final AttachmentStorage storage;
    private final AttachmentTypeDetector detector;
    private final RequestProperties properties;

    public StoredFiles(AttachmentStorage storage, AttachmentTypeDetector detector, RequestProperties properties) {
        this.storage = storage;
        this.detector = detector;
        this.properties = properties;
    }

    /** Must run in a transaction. */
    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("The file is empty.");
        }
        if (file.getSize() > properties.attachments().maxSize().toBytes()) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE,
                    "The file is larger than " + properties.attachments().maxSize().toMegabytes() + " MB.");
        }
        AttachmentType type;
        try {
            type = detector.detect(file::getInputStream).orElseThrow(() -> new ApiException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported file type. Accepted: PDF, DOCX, JPEG, PNG."));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String filename = cleanName(file.getOriginalFilename(), type);
        MessageDigest sha256 = sha256();
        String key;
        try (InputStream in = new DigestInputStream(file.getInputStream(), sha256)) {
            key = storage.store(in, filename, type.contentType());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        storage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("Could not delete orphan attachment {} after a rollback", key, e);
                    }
                }
            }
        });
        return new StoredFile(key, filename, type.contentType(), file.getSize(), HexFormat.of().formatHex(sha256.digest()));
    }

    public InputStream open(String storageKey) {
        return storage.load(storageKey);
    }

    /** Last path segment, no control characters, extension consistent with the real type. */
    static String cleanName(String original, AttachmentType detected) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}\"]", "").strip();
        Optional<AttachmentType> claimed = AttachmentType.byFilename(name);
        if (claimed.isPresent() && claimed.get() != detected) {
            throw ApiException.badRequest("The file name says " + claimed.get() + " but the content is " + detected
                    + ". Rename the file or upload the right one.");
        }
        if (claimed.isEmpty()) {
            name = (name.isEmpty() ? "piece-jointe" : name) + detected.extension();
        }
        if (name.length() > MAX_NAME) {
            name = name.substring(0, MAX_NAME - detected.extension().length()) + detected.extension();
        }
        return name;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
