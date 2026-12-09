package com.pfaPrjt.services.assistant.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "chat_message")
public class ChatMessage {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private UUID conversationId;

    @Column(nullable = false, updatable = false)
    private int seq;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private MessageRole role;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "answer_status", updatable = false)
    private AnswerStatus answerStatus;

    @Column(updatable = false)
    private String model;

    @Column(name = "latency_ms", updatable = false)
    private Integer latencyMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ChatMessage() {
    }

    public static ChatMessage question(UUID conversationId, int seq, String content, Instant now) {
        return new ChatMessage(conversationId, seq, MessageRole.USER, content, null, null, null, now);
    }

    public static ChatMessage answer(UUID conversationId, int seq, String content, AnswerStatus status,
            String model, int latencyMs, Instant now) {
        return new ChatMessage(conversationId, seq, MessageRole.ASSISTANT, content, status, model, latencyMs, now);
    }

    private ChatMessage(UUID conversationId, int seq, MessageRole role, String content, AnswerStatus status,
            String model, Integer latencyMs, Instant now) {
        this.id = UUID.randomUUID();
        this.conversationId = conversationId;
        this.seq = seq;
        this.role = role;
        this.content = content;
        this.answerStatus = status;
        this.model = model;
        this.latencyMs = latencyMs;
        this.createdAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public int getSeq() {
        return seq;
    }

    public MessageRole getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public AnswerStatus getAnswerStatus() {
        return answerStatus;
    }

    public String getModel() {
        return model;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
