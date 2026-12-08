package com.pfaPrjt.services.document.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** An institutional document: metadata and access rules. Its files are {@link DocumentVersion}s. */
@Entity
@Table(name = "document")
public class Document {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String title;

    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_code")
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Visibility visibility;

    @Column(name = "department_code")
    private String departmentCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "indexing_status", nullable = false)
    private IndexingStatus indexingStatus;

    @Column(name = "indexing_error")
    private String indexingError;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    @Version
    private long version;

    protected Document() {
    }

    /** A new document whose first file (version 1) is being uploaded; indexing is pending. */
    public Document(String title, String description, Category category, Visibility visibility,
            String departmentCode, UUID actor, Instant now) {
        this.id = UUID.randomUUID();
        this.title = title;
        this.description = description;
        this.category = category;
        this.visibility = visibility;
        this.departmentCode = departmentCode;
        this.status = DocumentStatus.ACTIVE;
        this.indexingStatus = IndexingStatus.PENDING;
        this.currentVersion = 1;
        this.createdAt = now;
        this.createdBy = actor;
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public void updateMetadata(String title, String description, Category category, UUID actor, Instant now) {
        this.title = title;
        this.description = description;
        this.category = category;
        touch(actor, now);
    }

    /** A new file was uploaded: it becomes current and must be indexed again. Returns its number. */
    public int addVersion(UUID actor, Instant now) {
        this.currentVersion++;
        this.indexingStatus = IndexingStatus.PENDING;
        this.indexingError = null;
        touch(actor, now);
        return currentVersion;
    }

    public void changeAccess(Visibility visibility, String departmentCode, UUID actor, Instant now) {
        this.visibility = visibility;
        this.departmentCode = departmentCode;
        touch(actor, now);
    }

    /** Logical deletion: hidden everywhere; rows and files are kept. */
    public void delete(UUID actor, Instant now) {
        this.status = DocumentStatus.DELETED;
        this.deletedAt = now;
        this.deletedBy = actor;
        touch(actor, now);
    }

    /** Indexing finished for the current version: INDEXED, or FAILED with a reason. */
    public void recordIndexingResult(boolean indexed, String error) {
        this.indexingStatus = indexed ? IndexingStatus.INDEXED : IndexingStatus.FAILED;
        this.indexingError = indexed ? null : error;
    }

    /** Asks for indexing again after a failure. */
    public void retryIndexing(UUID actor, Instant now) {
        this.indexingStatus = IndexingStatus.PENDING;
        this.indexingError = null;
        touch(actor, now);
    }

    private void touch(UUID actor, Instant now) {
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public boolean isActive() {
        return status == DocumentStatus.ACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public Category getCategory() {
        return category;
    }

    public Visibility getVisibility() {
        return visibility;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public IndexingStatus getIndexingStatus() {
        return indexingStatus;
    }

    public String getIndexingError() {
        return indexingError;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }
}
