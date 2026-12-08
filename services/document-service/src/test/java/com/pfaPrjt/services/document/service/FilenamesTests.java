package com.pfaPrjt.services.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.pfaPrjt.services.document.error.ApiException;

class FilenamesTests {

    @Test
    void keepsOnlyASafeDisplayName() {
        assertThat(Filenames.clean("C:\\Users\\me\\Règlement.PDF", AcceptedFileType.PDF)).isEqualTo("Règlement.PDF");
        assertThat(Filenames.clean("../../etc/passwd.txt", AcceptedFileType.TXT)).isEqualTo("passwd.txt");
        assertThat(Filenames.clean("a\"b\n.pdf", AcceptedFileType.PDF)).isEqualTo("ab.pdf");
        assertThat(Filenames.clean(null, AcceptedFileType.DOCX)).isEqualTo("document.docx");
        assertThat(Filenames.clean("x".repeat(300) + ".pdf", AcceptedFileType.PDF)).hasSize(255).endsWith(".pdf");
    }

    @Test
    void theExtensionMustMatchTheContent() {
        assertThatThrownBy(() -> Filenames.clean("cv.docx", AcceptedFileType.PDF)).isInstanceOf(ApiException.class);
    }
}
