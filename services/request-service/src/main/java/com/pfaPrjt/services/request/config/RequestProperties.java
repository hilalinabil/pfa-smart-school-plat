package com.pfaPrjt.services.request.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Settings under {@code requests.*} (config-repo/request-service.yml). */
@Validated
@ConfigurationProperties("requests")
public record RequestProperties(@Valid @NotNull Attachments attachments) {

    /**
     * @param storagePath   folder of the request-attachments-storage volume
     *                      ({@code REQUEST_ATTACHMENTS_STORAGE_PATH})
     * @param maxSize       largest accepted file
     * @param maxPerRequest most files on one request
     */
    public record Attachments(@NotBlank String storagePath, @DefaultValue("10MB") @NotNull DataSize maxSize,
            @DefaultValue("10") @Min(1) int maxPerRequest) {
    }
}
