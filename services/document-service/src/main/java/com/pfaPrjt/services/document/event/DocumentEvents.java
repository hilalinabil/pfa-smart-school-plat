package com.pfaPrjt.services.document.event;

import java.util.UUID;

/**
 * Payloads published on document.events (version 1), keyed by documentId.
 * Schemas: contracts/events/document.events.md.
 */
public final class DocumentEvents {

    public static final String DOCUMENT_UPLOADED = "DocumentUploaded";
    public static final String PROCESSING_REQUESTED = "DocumentProcessingRequested";
    public static final String METADATA_UPDATED = "DocumentMetadataUpdated";
    public static final String ACCESS_CHANGED = "DocumentAccessChanged";
    public static final String DOCUMENT_DELETED = "DocumentDeleted";

    private DocumentEvents() {
    }

    /** Why indexing was requested. */
    public enum ProcessingReason {
        UPLOAD, NEW_VERSION, RETRY
    }

    /** A new document (version 1) was uploaded. For notification, audit and reporting. */
    public record DocumentUploaded(
            UUID documentId,
            String title,
            String categoryCode,
            String visibility,
            String departmentCode,
            int versionNumber,
            String filename,
            String contentType,
            long sizeBytes,
            UUID uploadedBy) {
    }

    /**
     * README §7.1 step 5: the Ingestion Worker must index this version. Carries everything it
     * needs: where the file is (storage key in the read-only document-storage volume), what it is,
     * and the access rules to attach to every chunk.
     */
    public record DocumentProcessingRequested(
            UUID documentId,
            int versionNumber,
            String storageKey,
            String contentType,
            String sha256,
            String filename,
            String title,
            String categoryCode,
            String visibility,
            String departmentCode,
            ProcessingReason reason,
            UUID requestedBy) {
    }

    /** Title, description or category changed (snapshot after the change). */
    public record DocumentMetadataUpdated(
            UUID documentId,
            String title,
            String description,
            String categoryCode,
            UUID updatedBy) {
    }

    /** Access rules changed: the Ingestion Worker updates the access metadata of the chunks. */
    public record DocumentAccessChanged(
            UUID documentId,
            String visibility,
            String departmentCode,
            String previousVisibility,
            String previousDepartmentCode,
            UUID changedBy) {
    }

    /** Logical deletion: the Ingestion Worker removes the chunks; the assistant must not cite it. */
    public record DocumentDeleted(UUID documentId, UUID deletedBy) {
    }
}
