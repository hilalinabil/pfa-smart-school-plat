package com.pfaPrjt.services.notification.entity;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** Who asked for the indexing of a document version; removed once the result is notified. */
@Entity
@Table(name = "indexing_request")
@IdClass(IndexingRequest.Key.class)
public class IndexingRequest {

    public record Key(UUID documentId, int versionNumber) implements Serializable {
        public Key() {
            this(null, 0);
        }
    }

    @Id
    @Column(name = "document_id")
    private UUID documentId;

    @Id
    @Column(name = "version_number")
    private int versionNumber;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(nullable = false)
    private String title;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IndexingRequest() {
    }

    public IndexingRequest(UUID documentId, int versionNumber, UUID requestedBy, String title, Instant now) {
        this.documentId = documentId;
        this.versionNumber = versionNumber;
        this.requestedBy = requestedBy;
        this.title = title;
        this.createdAt = now;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public String getTitle() {
        return title;
    }
}
