package com.pfaPrjt.services.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.pfaPrjt.services.document.TestFiles;

class FileTypeDetectorTests {

    private final FileTypeDetector detector = new FileTypeDetector();

    private Optional<AcceptedFileType> detect(byte[] bytes) throws Exception {
        return detector.detect(() -> new ByteArrayInputStream(bytes));
    }

    @Test
    void detectsTheAcceptedTypesFromTheirContent() throws Exception {
        assertThat(detect(TestFiles.pdf())).contains(AcceptedFileType.PDF);
        assertThat(detect(TestFiles.docx())).contains(AcceptedFileType.DOCX);
        assertThat(detect(TestFiles.text())).contains(AcceptedFileType.TXT);
        // Windows-1252 French text (not UTF-8) is still text.
        assertThat(detect("Année universitaire, réinscription".getBytes(Charset.forName("windows-1252"))))
                .contains(AcceptedFileType.TXT);
    }

    @Test
    void rejectsEverythingElse() throws Exception {
        assertThat(detect(new byte[0])).isEmpty();
        assertThat(detect(TestFiles.binary())).isEmpty();
        assertThat(detect(TestFiles.otherZip())).isEmpty();
        assertThat(detect(new byte[] {'P', 'K', 3, 4, 1, 2, 3})).isEmpty();   // corrupt ZIP
    }
}
