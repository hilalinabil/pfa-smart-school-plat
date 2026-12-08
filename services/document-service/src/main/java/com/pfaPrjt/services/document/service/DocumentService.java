package com.pfaPrjt.services.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.pfaPrjt.services.document.config.DocumentProperties;
import com.pfaPrjt.services.document.dto.DocumentDtos.CategoryRef;
import com.pfaPrjt.services.document.dto.DocumentDtos.DocumentResponse;
import com.pfaPrjt.services.document.dto.DocumentDtos.UploadDocumentForm;
import com.pfaPrjt.services.document.dto.DocumentDtos.VersionResponse;
import com.pfaPrjt.services.document.entity.Category;
import com.pfaPrjt.services.document.entity.Document;
import com.pfaPrjt.services.document.entity.DocumentStatus;
import com.pfaPrjt.services.document.entity.DocumentVersion;
import com.pfaPrjt.services.document.entity.DocumentVersion.StoredFile;
import com.pfaPrjt.services.document.error.ApiException;
import com.pfaPrjt.services.document.repository.DocumentRepository;
import com.pfaPrjt.services.document.repository.DocumentVersionRepository;

/**
 * Upload, read and download of documents (README §7.1). Generic: any accepted file is handled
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
    private final Clock clock;

    public DocumentService(DocumentRepository documents, DocumentVersionRepository versions,
            CategoryService categories, DocumentStorage storage, FileTypeDetector detector,
            DocumentProperties properties, Clock clock) {
        this.documents = documents;
        this.versions = versions;
        this.categories = categories;
        this.storage = storage;
        this.detector = detector;
        this.properties = properties;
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
        log.info("Document {} uploaded by {} ({}, {} bytes)", document.getId(), caller.userId(),
                stored.contentType(), stored.sizeBytes());
        return toResponse(document, version);
    }

    @Transactional(readOnly = true)
    public DocumentResponse get(UUID id, CallerAccess caller) {
        Document document = readable(id, caller);
        return toResponse(document, currentVersion(document));
    }

    /** The current file of a readable document. */
    @Transactional(readOnly = true)
    public FileDownload download(UUID id, CallerAccess caller) {
        Document document = readable(id, caller);
        DocumentVersion version = currentVersion(document);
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
                new VersionResponse(version.getVersionNumber(), version.getOriginalFilename(),
                        version.getContentType(), version.getSizeBytes(), version.getSha256(),
                        version.getUploadedAt(), version.getUploadedBy()),
                document.getCreatedAt(), document.getCreatedBy(), document.getUpdatedAt(), document.getUpdatedBy());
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
