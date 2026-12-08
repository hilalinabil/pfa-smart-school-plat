package com.pfaPrjt.services.document.dto;

import java.time.Instant;
import java.util.UUID;

import com.pfaPrjt.services.document.entity.IndexingStatus;
import com.pfaPrjt.services.document.entity.Visibility;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class DocumentDtos {

    private DocumentDtos() {
    }

    /** Form fields sent with the file in the multipart upload request. */
    public record UploadDocumentForm(
            @NotBlank @Size(max = 300) String title,
            @Size(max = 4000) String description,
            @NotBlank String categoryCode,
            @NotNull Visibility visibility,
            @Pattern(regexp = "^$|^[a-z0-9][a-z0-9_-]{0,99}$", message = "must be a department code") String departmentCode) {
    }

    public record CategoryRef(String code, String name) {
    }

    public record VersionResponse(int number, String filename, String contentType, long sizeBytes, String sha256,
            Instant uploadedAt, UUID uploadedBy) {
    }

    public record DocumentResponse(
            UUID id,
            String title,
            String description,
            CategoryRef category,
            Visibility visibility,
            String departmentCode,
            IndexingStatus indexingStatus,
            String indexingError,
            VersionResponse currentVersion,
            Instant createdAt,
            UUID createdBy,
            Instant updatedAt,
            UUID updatedBy) {
    }
}
