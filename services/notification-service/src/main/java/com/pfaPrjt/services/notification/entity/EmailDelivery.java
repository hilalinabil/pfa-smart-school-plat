package com.pfaPrjt.services.notification.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Record that an email was sent. Never holds its parameters or body (one-time secrets). */
@Entity
@Table(name = "email_delivery")
public class EmailDelivery {

    @Id
    private UUID id;

    @Column(name = "source_event_id", nullable = false, updatable = false)
    private UUID sourceEventId;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    @Column(name = "recipient_email", nullable = false, updatable = false)
    private String recipientEmail;

    @Column(nullable = false, updatable = false)
    private String template;

    @Column(nullable = false, updatable = false)
    private String status;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    protected EmailDelivery() {
    }

    public static EmailDelivery sent(UUID sourceEventId, UUID recipientId, String email, String template,
            Instant now) {
        EmailDelivery d = new EmailDelivery();
        d.id = UUID.randomUUID();
        d.sourceEventId = sourceEventId;
        d.recipientId = recipientId;
        d.recipientEmail = email;
        d.template = template;
        d.status = "SENT";
        d.sentAt = now;
        return d;
    }

    public String getTemplate() {
        return template;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }
}
