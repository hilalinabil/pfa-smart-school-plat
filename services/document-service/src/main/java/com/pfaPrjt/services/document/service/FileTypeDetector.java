package com.pfaPrjt.services.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.springframework.stereotype.Component;

/**
 * Detects the real type of an uploaded file from its bytes, never from what the client claims:
 * <ul>
 *   <li>PDF: {@code %PDF-} header in the first KiB (the format allows a few bytes before it);</li>
 *   <li>DOCX: a ZIP archive containing {@code word/document.xml} (only entry names are read, so
 *       a ZIP bomb is never expanded);</li>
 *   <li>TXT: no binary content (NUL or other control bytes). Any 8-bit encoding is accepted,
 *       because real French files are often Windows-1252 rather than UTF-8.</li>
 * </ul>
 */
@Component
public class FileTypeDetector {

    private static final int HEAD = 1024;
    private static final int TEXT_SAMPLE = 64 * 1024;
    private static final int MAX_ZIP_ENTRIES = 10_000;

    @FunctionalInterface
    public interface Content {
        InputStream open() throws IOException;
    }

    /** The detected type, or empty if the file is not one of the {@link AcceptedFileType}s. */
    public Optional<AcceptedFileType> detect(Content content) throws IOException {
        byte[] head;
        try (InputStream in = content.open()) {
            head = in.readNBytes(HEAD);
        }
        if (head.length == 0) {
            return Optional.empty();
        }
        if (new String(head, StandardCharsets.ISO_8859_1).contains("%PDF-")) {
            return Optional.of(AcceptedFileType.PDF);
        }
        if (isZip(head)) {
            return isWordDocument(content) ? Optional.of(AcceptedFileType.DOCX) : Optional.empty();
        }
        return isText(content) ? Optional.of(AcceptedFileType.TXT) : Optional.empty();
    }

    private static boolean isZip(byte[] head) {
        return head.length >= 4 && head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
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
            return false;   // corrupt archive
        }
    }

    private static boolean isText(Content content) throws IOException {
        try (InputStream in = content.open()) {
            byte[] sample = in.readNBytes(TEXT_SAMPLE);
            for (byte b : sample) {
                int c = b & 0xFF;
                boolean control = c < 0x20 && c != '\t' && c != '\n' && c != '\r' && c != '\f';
                if (control || c == 0x7F) {
                    return false;
                }
            }
            return true;
        }
    }
}
