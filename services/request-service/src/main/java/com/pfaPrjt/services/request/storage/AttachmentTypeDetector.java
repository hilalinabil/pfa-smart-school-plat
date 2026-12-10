package com.pfaPrjt.services.request.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.springframework.stereotype.Component;

/**
 * Detects the real type of an uploaded file from its bytes, never from what the client claims
 * (same rules as the Document Service, plus images):
 * <ul>
 *   <li>PDF: {@code %PDF-} in the first KiB;</li>
 *   <li>DOCX: a ZIP containing {@code word/document.xml} (entry names only: no ZIP bomb);</li>
 *   <li>JPEG: {@code FF D8 FF}; PNG: the 8-byte PNG signature.</li>
 * </ul>
 */
@Component
public class AttachmentTypeDetector {

    private static final int HEAD = 1024;
    private static final int MAX_ZIP_ENTRIES = 10_000;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    @FunctionalInterface
    public interface Content {
        InputStream open() throws IOException;
    }

    public Optional<AttachmentType> detect(Content content) throws IOException {
        byte[] head;
        try (InputStream in = content.open()) {
            head = in.readNBytes(HEAD);
        }
        if (head.length < 4) {
            return Optional.empty();
        }
        if (new String(head, StandardCharsets.ISO_8859_1).contains("%PDF-")) {
            return Optional.of(AttachmentType.PDF);
        }
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF) {
            return Optional.of(AttachmentType.JPEG);
        }
        if (startsWith(head, PNG)) {
            return Optional.of(AttachmentType.PNG);
        }
        if (head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4 && isWordDocument(content)) {
            return Optional.of(AttachmentType.DOCX);
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] head, byte[] prefix) {
        if (head.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (head[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isWordDocument(Content content) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(content.open())) {
            ZipEntry entry;
            int entries = 0;
            while ((entry = zip.getNextEntry()) != null && entries++ < MAX_ZIP_ENTRIES) {
                if ("word/document.xml".equals(entry.getName())) {
                    return true;
                }
            }
            return false;
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }
}
