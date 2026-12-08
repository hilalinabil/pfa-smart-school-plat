package com.pfaPrjt.services.document.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Settings under {@code documents.*} (config-repo/document-service.yml). */
@Validated
@ConfigurationProperties("documents")
public record DocumentProperties(@Valid @NotNull Storage storage, @Valid @DefaultValue Upload upload) {

    /** @param path directory of the document files ({@code DOCUMENT_STORAGE_PATH}, a Docker volume) */
    public record Storage(@NotBlank String path) {
    }

    /**
     * @param maxSize largest accepted file. Keep {@code spring.servlet.multipart.max-file-size}
     *                and the Nginx / gateway limits at least this high.
     */
    public record Upload(@DefaultValue("20MB") @NotNull DataSize maxSize) {
    }
}
