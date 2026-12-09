package com.pfaPrjt.services.assistant.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A source cited by an assistant message, copied from the AI Service answer. */
@Entity
@Table(name = "message_citation")
public class MessageCitation {

    @Id
    private UUID id;

    @Column(name = "message_id", nullable = false, updatable = false)
    private UUID messageId;

    @Column(name = "citation_index", nullable = false, updatable = false)
    private int citationIndex;

    @Column(name = "chunk_id", nullable = false, updatable = false)
    private UUID chunkId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(nullable = false, updatable = false)
    private String title;

    @Column(nullable = false, updatable = false)
    private String filename;

    @Column(name = "page_number", updatable = false)
    private Integer pageNumber;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String excerpt;

    @Column(nullable = false, updatable = false)
    private double score;

    protected MessageCitation() {
    }

    public MessageCitation(UUID messageId, int citationIndex, UUID chunkId, UUID documentId, int versionNumber,
            String title, String filename, Integer pageNumber, String excerpt, double score) {
        this.id = UUID.randomUUID();
        this.messageId = messageId;
        this.citationIndex = citationIndex;
        this.chunkId = chunkId;
        this.documentId = documentId;
        this.versionNumber = versionNumber;
        this.title = title;
        this.filename = filename;
        this.pageNumber = pageNumber;
        this.excerpt = excerpt;
        this.score = score;
    }

    public UUID getMessageId() {
        return messageId;
    }

    public int getCitationIndex() {
        return citationIndex;
    }

    public UUID getChunkId() {
        return chunkId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public String getTitle() {
        return title;
    }

    public String getFilename() {
        return filename;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public String getExcerpt() {
        return excerpt;
    }

    public double getScore() {
        return score;
    }
}
