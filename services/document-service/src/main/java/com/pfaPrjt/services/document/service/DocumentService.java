package com.pfaPrjt.services.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.pfaPrjt.services.document.config.DocumentProperties;
import com.pfaPrjt.services.document.dto.DocumentDtos.CategoryRef;
import com.pfaPrjt.services.document.dto.DocumentDtos.ChangeAccessRequest;
import com.pfaPrjt.services.document.dto.DocumentDtos.DocumentResponse;
import com.pfaPrjt.services.document.dto.DocumentDtos.PageResponse;
import com.pfaPrjt.services.document.dto.DocumentDtos.UpdateDocumentRequest;
import com.pfaPrjt.services.document.dto.DocumentDtos.UploadDocumentForm;
import com.pfaPrjt.services.document.dto.DocumentDtos.VersionResponse;
import com.pfaPrjt.services.document.entity.Category;
import com.pfaPrjt.services.document.entity.Document;
import com.pfaPrjt.services.document.entity.DocumentStatus;
import com.pfaPrjt.services.document.entity.DocumentVersion;
import com.pfaPrjt.services.document.entity.DocumentVersion.StoredFile;
import com.pfaPrjt.services.document.entity.IndexingStatus;
import com.pfaPrjt.services.document.entity.Visibility;
import com.pfaPrjt.services.document.error.ApiException;
import com.pfaPrjt.services.document.event.DocumentEvents;
import com.pfaPrjt.services.document.event.DocumentEvents.ProcessingReason;
import com.pfaPrjt.services.document.event.OutboxWriter;
import com.pfaPrjt.services.document.event.Topics;
import com.pfaPrjt.services.document.repository.DocumentRepository;
import com.pfaPrjt.services.document.repository.DocumentVersionRepository;

/**
 * Documents (README §4.2, §7.1): upload, search, read, download, metadata, versions, access
 * rules and logical deletion. Generic: any accepted file is handled
 * the same way, whatever it contains.
 *
 * <p>A document the caller may not read is reported as not found (404), so its existence is
 * not revealed.
 */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    static final String NOT_FOUND = "Document not found.";

    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final CategoryService categories;
    private final DocumentStorage storage;
    private final FileTypeDetector detector;
    private final DocumentProperties properties;
    private final OutboxWriter outbox;
    private final Clock clock;

    public DocumentService(DocumentRepository documents, DocumentVersionRepository versions,
            CategoryService categories, DocumentStorage storage, FileTypeDetector detector,
            DocumentProperties properties, OutboxWriter outbox, Clock clock) {
        this.documents = documents;
        this.versions = versions;
        this.categories = categories;
        this.storage = storage;
        this.detector = detector;
        this.properties = properties;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Stores the file and creates the document with version 1, indexing PENDING. */
    @Transactional
    public DocumentResponse upload(UploadDocumentForm form, MultipartFile file, CallerAccess caller) {
        String department = blankToNull(form.departmentCode());
        if (!caller.can(CallerAccess.UPLOAD, department)) {
            throw ApiException.forbidden(department == null
                    ? "Your roles are limited to departments " + caller.departments() + ": choose one of them."
                    : "You cannot upload documents for department " + department + ".");
        }
        Category category = categories.require(form.categoryCode());
        Instant now = clock.instant();

        StoredFile stored = store(file);
        Document document = documents.save(new Document(form.title().trim(), blankToNull(form.description()),
                category, form.visibility(), department, caller.userId(), now));
        DocumentVersion version = versions.save(new DocumentVersion(document.getId(), 1, stored, caller.userId(), now));
        outbox.append(Topics.DOCUMENT_EVENTS, document.getId(), DocumentEvents.DOCUMENT_UPLOADED,
                new DocumentEvents.DocumentUploaded(document.getId(), document.getTitle(), category.getCode(),
                        document.getVisibility().name(), department, 1, stored.filename(), stored.contentType(),
                        stored.sizeBytes(), caller.userId()));
        requestProcessing(document, version, ProcessingReason.UPLOAD, caller.userId());
        log.info("Document {} uploaded by {} ({}, {} bytes)", document.getId(), caller.userId(),
                stored.contentType(), stored.sizeBytes());
        return toResponse(document, version);
    }

    @Transactional(readOnly = true)
    public DocumentResponse get(UUID id, CallerAccess caller) {
        Document document = readable(id, caller);
        return toResponse(document, currentVersion(document));
    }

    /** Active documents the caller may read, most recently updated first. */
    @Transactional(readOnly = true)
    public PageResponse<DocumentResponse> search(DocumentSearch.Filters filters, CallerAccess caller,
            Pageable pageable) {
        Page<Document> page = documents.findAll(DocumentSearch.visibleTo(caller, filters), pageable);
        Map<UUID, DocumentVersion> current = new HashMap<>();
        if (page.hasContent()) {
            Map<UUID, Integer> wanted = new HashMap<>();
            page.forEach(document -> wanted.put(document.getId(), document.getCurrentVersion()));
            versions.findByDocumentIdIn(wanted.keySet()).stream()
                    .filter(version -> wanted.get(version.getDocumentId()) == version.getVersionNumber())
                    .forEach(version -> current.put(version.getDocumentId(), version));
        }
        return new PageResponse<>(page.getContent().stream()
                .map(document -> toResponse(document, current.get(document.getId()))).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    /** Title, description and category. Needs document:update on the document's department. */
    @Transactional
    public DocumentResponse update(UUID id, UpdateDocumentRequest request, CallerAccess caller) {
        Document document = manageable(id, caller, CallerAccess.UPDATE);
        Category category = categories.require(request.categoryCode());
        document.updateMetadata(request.title().trim(), blankToNull(request.description()), category,
                caller.userId(), clock.instant());
        outbox.append(Topics.DOCUMENT_EVENTS, id, DocumentEvents.METADATA_UPDATED,
                new DocumentEvents.DocumentMetadataUpdated(id, document.getTitle(), document.getDescription(),
                        category.getCode(), caller.userId()));
        log.info("Document {} metadata updated by {}", id, caller.userId());
        return toResponse(document, currentVersion(document));
    }

    /** Uploads a new file; it becomes the current version and indexing starts again. */
    @Transactional
    public DocumentResponse addVersion(UUID id, MultipartFile file, CallerAccess caller) {
        Document document = manageable(id, caller, CallerAccess.UPDATE);
        StoredFile stored = store(file);
        Instant now = clock.instant();
        int number = document.addVersion(caller.userId(), now);
        DocumentVersion version = versions.save(new DocumentVersion(id, number, stored, caller.userId(), now));
        requestProcessing(document, version, ProcessingReason.NEW_VERSION, caller.userId());
        log.info("Document {} version {} uploaded by {}", id, number, caller.userId());
        return toResponse(document, version);
    }

    @Transactional(readOnly = true)
    public List<VersionResponse> versions(UUID id, CallerAccess caller) {
        readable(id, caller);
        return versions.findByDocumentIdOrderByVersionNumberDesc(id).stream()
                .map(DocumentService::toVersionResponse).toList();
    }

    /**
     * Visibility and department. Needs document:manage-access on both the current and the new
     * department, so nobody can move a document out of, or into, a department they do not manage.
     */
    @Transactional
    public DocumentResponse changeAccess(UUID id, ChangeAccessRequest request, CallerAccess caller) {
        Document document = manageable(id, caller, CallerAccess.MANAGE_ACCESS);
        String department = blankToNull(request.departmentCode());
        if (!caller.can(CallerAccess.MANAGE_ACCESS, department)) {
            throw ApiException.forbidden("You cannot give documents to department "
                    + (department == null ? "(none)" : department) + ".");
        }
        Visibility previousVisibility = document.getVisibility();
        String previousDepartment = document.getDepartmentCode();
        document.changeAccess(request.visibility(), department, caller.userId(), clock.instant());
        outbox.append(Topics.DOCUMENT_EVENTS, id, DocumentEvents.ACCESS_CHANGED,
                new DocumentEvents.DocumentAccessChanged(id, request.visibility().name(), department,
                        previousVisibility.name(), previousDepartment, caller.userId()));
        log.info("Document {} access changed to {} / {} by {}", id, request.visibility(), department, caller.userId());
        return toResponse(document, currentVersion(document));
    }

    /** Logical deletion; files and versions are kept. */
    @Transactional
    public void delete(UUID id, CallerAccess caller) {
        Document document = manageable(id, caller, CallerAccess.DELETE);
        document.delete(caller.userId(), clock.instant());
        outbox.append(Topics.DOCUMENT_EVENTS, id, DocumentEvents.DOCUMENT_DELETED,
                new DocumentEvents.DocumentDeleted(id, caller.userId()));
        log.info("Document {} deleted by {}", id, caller.userId());
    }

    /** Asks the Ingestion Worker again to index a document whose indexing FAILED. */
    @Transactional
    public DocumentResponse retryIndexing(UUID id, CallerAccess caller) {
        Document document = manageable(id, caller, CallerAccess.UPDATE);
        if (document.getIndexingStatus() != IndexingStatus.FAILED) {
            throw ApiException.conflict("Only a document whose indexing failed can be resubmitted (status is "
                    + document.getIndexingStatus() + ").");
        }
        document.retryIndexing(caller.userId(), clock.instant());
        DocumentVersion version = currentVersion(document);
        requestProcessing(document, version, ProcessingReason.RETRY, caller.userId());
        log.info("Document {} resubmitted for indexing by {}", id, caller.userId());
        return toResponse(document, version);
    }

    /**
     * Result from the Ingestion Worker. Ignored when the document is unknown or deleted, or when
     * the result is for an older version than the current one (a newer upload is being indexed).
     */
    @Transactional
    public void applyIndexingResult(UUID id, int versionNumber, boolean indexed, String error) {
        Document document = documents.findById(id).orElse(null);
        if (document == null || !document.isActive()) {
            log.info("Indexing result for unknown or deleted document {} ignored", id);
            return;
        }
        if (versionNumber != document.getCurrentVersion()) {
            log.info("Indexing result for document {} version {} ignored: current version is {}", id,
                    versionNumber, document.getCurrentVersion());
            return;
        }
        String reason = error == null ? null : error.length() > 1000 ? error.substring(0, 1000) : error;
        document.recordIndexingResult(indexed, reason);
        if (indexed) {
            log.info("Document {} version {} indexed", id, versionNumber);
        } else {
            log.warn("Indexing of document {} version {} failed: {}", id, versionNumber, reason);
        }
    }

    /** The current file of a readable document. */
    @Transactional(readOnly = true)
    public FileDownload download(UUID id, CallerAccess caller) {
        return download(id, null, caller);
    }

    /** A given version's file (current one when {@code versionNumber} is null). */
    @Transactional(readOnly = true)
    public FileDownload download(UUID id, Integer versionNumber, CallerAccess caller) {
        Document document = readable(id, caller);
        DocumentVersion version = versionNumber == null ? currentVersion(document)
                : versions.findByDocumentIdAndVersionNumber(id, versionNumber)
                        .orElseThrow(() -> ApiException.notFound("Version not found."));
        String key = version.getStorageKey();
        return new FileDownload(version.getOriginalFilename(), version.getContentType(), version.getSizeBytes(),
                () -> storage.load(key));
    }

    /** What the controller needs to stream a file; the content is opened only when sent. */
    public record FileDownload(String filename, String contentType, long sizeBytes, Opener content) {

        @FunctionalInterface
        public interface Opener {
            InputStream open();
        }
    }

    // ---------------------------------------------------------------- helpers

    private Document readable(UUID id, CallerAccess caller) {
        return documents.findByIdAndStatus(id, DocumentStatus.ACTIVE)
                .filter(document -> caller.canRead(document.getVisibility(), document.getDepartmentCode()))
                .orElseThrow(() -> ApiException.notFound(NOT_FOUND));
    }

    private void requestProcessing(Document document, DocumentVersion version, ProcessingReason reason, UUID actor) {
        outbox.append(Topics.DOCUMENT_EVENTS, document.getId(), DocumentEvents.PROCESSING_REQUESTED,
                new DocumentEvents.DocumentProcessingRequested(document.getId(), version.getVersionNumber(),
                        version.getStorageKey(), version.getContentType(), version.getSha256(),
                        version.getOriginalFilename(), document.getTitle(), document.getCategory().getCode(),
                        document.getVisibility().name(), document.getDepartmentCode(), reason, actor));
    }

    /** Readable (else 404) and the caller holds {@code permission} for its department (else 403). */
    private Document manageable(UUID id, CallerAccess caller, String permission) {
        Document document = readable(id, caller);
        if (!caller.can(permission, document.getDepartmentCode())) {
            throw ApiException.forbidden("You do not have permission to perform this action on this document.");
        }
        return document;
    }

    private DocumentVersion currentVersion(Document document) {
        return versions.findByDocumentIdAndVersionNumber(document.getId(), document.getCurrentVersion())
                .orElseThrow(() -> new IllegalStateException("Missing current version of " + document.getId()));
    }

    /**
     * Validates the file (size, real type, extension) and writes it to storage. If the surrounding
     * transaction does not commit, the file is deleted again, so no orphan file is left behind.
     */
    StoredFile store(MultipartFile file) {
        long maxSize = properties.upload().maxSize().toBytes();
        if (file.isEmpty()) {
            throw ApiException.badRequest("The file is empty.");
        }
        if (file.getSize() > maxSize) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE,
                    "The file is larger than " + properties.upload().maxSize().toMegabytes() + " MB.");
        }
        AcceptedFileType type;
        try {
            type = detector.detect(file::getInputStream).orElseThrow(() -> new ApiException(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported file type. Accepted: PDF, DOCX, TXT."));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String filename = Filenames.clean(file.getOriginalFilename(), type);

        MessageDigest sha256 = sha256();
        String key;
        try (InputStream in = new DigestInputStream(file.getInputStream(), sha256)) {
            key = storage.store(in, filename, type.contentType());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        deleteOnRollback(key);
        return new StoredFile(key, filename, type.contentType(), file.getSize(),
                HexFormat.of().formatHex(sha256.digest()));
    }

    private void deleteOnRollback(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        storage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("Could not delete orphan file {} after a rollback", key, e);
                    }
                }
            }
        });
    }

    static DocumentResponse toResponse(Document document, DocumentVersion version) {
        Category category = document.getCategory();
        return new DocumentResponse(document.getId(), document.getTitle(), document.getDescription(),
                new CategoryRef(category.getCode(), category.getName()), document.getVisibility(),
                document.getDepartmentCode(), document.getIndexingStatus(), document.getIndexingError(),
                version == null ? null : toVersionResponse(version),
                document.getCreatedAt(), document.getCreatedBy(), document.getUpdatedAt(), document.getUpdatedBy());
    }

    static VersionResponse toVersionResponse(DocumentVersion version) {
        return new VersionResponse(version.getVersionNumber(), version.getOriginalFilename(),
                version.getContentType(), version.getSizeBytes(), version.getSha256(),
                version.getUploadedAt(), version.getUploadedBy());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
