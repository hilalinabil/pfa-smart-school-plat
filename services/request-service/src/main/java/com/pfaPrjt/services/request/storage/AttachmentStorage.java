package com.pfaPrjt.services.request.storage;

import java.io.InputStream;

/**
 * Where request attachments live (README §5 "File storage"). Business code only knows storage keys;
 * the implementation decides where bytes go. Today {@code LocalAttachmentStorage} (a Docker volume);
 * later an S3-compatible backend can be added without changing callers.
 */
public interface AttachmentStorage {

    /** Stores the content and returns its new storage key. The filename is informational only. */
    String store(InputStream content, String filename, String contentType);

    /** Opens the content of a key returned by {@link #store}. The caller closes the stream. */
    InputStream load(String storageKey);

    /** Removes the content; does nothing if it does not exist. */
    void delete(String storageKey);
}
