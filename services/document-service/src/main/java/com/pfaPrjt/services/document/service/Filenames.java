package com.pfaPrjt.services.document.service;

import java.util.Optional;

import com.pfaPrjt.services.document.error.ApiException;

/**
 * The name shown to users when they download a file. Only for display: storage never uses it.
 */
final class Filenames {

    private static final int MAX_LENGTH = 255;

    private Filenames() {
    }

    /**
     * Keeps the last path segment (some browsers send a full path), removes control characters,
     * and checks the extension against the detected type: a file named {@code .pdf} must really be
     * a PDF. A name without an accepted extension gets the right one appended.
     */
    static String clean(String original, AcceptedFileType detected) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}\"]", "").strip();
        Optional<AcceptedFileType> claimed = AcceptedFileType.byFilename(name);
        if (claimed.isPresent() && claimed.get() != detected) {
            throw ApiException.badRequest("The file name says " + claimed.get() + " but the content is "
                    + detected + ". Rename the file or upload the right one.");
        }
        if (claimed.isEmpty()) {
            name = (name.isEmpty() ? "document" : name) + detected.extension();
        }
        if (name.length() > MAX_LENGTH) {
            String extension = detected.extension();
            name = name.substring(0, MAX_LENGTH - extension.length()) + extension;
        }
        return name;
    }
}
