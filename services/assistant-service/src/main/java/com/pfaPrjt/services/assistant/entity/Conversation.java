package com.pfaPrjt.services.assistant.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "conversation")
public class Conversation {

    public static final int TITLE_MAX = 200;
    public static final String DEFAULT_TITLE = "Nouvelle conversation";
    private static final int AUTO_TITLE_LENGTH = 80;

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(nullable = false, length = TITLE_MAX)
    private String title;

    @Column(name = "auto_title", nullable = false)
    private boolean autoTitle;

    @Column(name = "message_count", nullable = false)
    private int messageCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Conversation() {
    }

    /** @param title null: "Nouvelle conversation" until the first question gives it a title */
    public Conversation(UUID ownerId, String title, Instant now) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.autoTitle = title == null;
        this.title = autoTitle ? DEFAULT_TITLE : title;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void rename(String title, Instant now) {
        this.title = title;
        this.autoTitle = false;
        this.updatedAt = now;
    }

    /** Reserves the sequence numbers of one exchange (question + answer); returns the question's. */
    public int appendExchange(String question, Instant now) {
        if (autoTitle && messageCount == 0) {
            String oneLine = question.strip().replaceAll("\\s+", " ");
            title = oneLine.length() <= AUTO_TITLE_LENGTH ? oneLine : oneLine.substring(0, AUTO_TITLE_LENGTH - 1) + "…";
        }
        int questionSeq = messageCount + 1;
        messageCount += 2;
        updatedAt = now;
        return questionSeq;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public int getMessageCount() {
        return messageCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
