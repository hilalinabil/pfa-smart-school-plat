package com.pfaPrjt.services.notification.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import com.pfaPrjt.services.notification.config.NotificationProperties;
import com.pfaPrjt.services.notification.entity.EmailDelivery;
import com.pfaPrjt.services.notification.repository.EmailDeliveryRepository;
import com.pfaPrjt.services.notification.service.MailTemplates.RenderedMail;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Sends one templated email (text + HTML) and records the delivery, without its parameters.
 * An SMTP failure is thrown, so the Kafka consumer retries it with back-off.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;
    private final MailTemplates templates;
    private final EmailDeliveryRepository deliveries;
    private final NotificationProperties properties;
    private final MeterRegistry meters;
    private final Clock clock;

    public EmailService(JavaMailSender mailSender, MailTemplates templates, EmailDeliveryRepository deliveries,
            NotificationProperties properties, MeterRegistry meters, Clock clock) {
        this.mailSender = mailSender;
        this.templates = templates;
        this.deliveries = deliveries;
        this.properties = properties;
        this.meters = meters;
        this.clock = clock;
    }

    /** Must run inside the consumer's transaction (delivery record + processed event together). */
    public void send(UUID sourceEventId, UUID recipientId, String email, String template,
            Map<String, String> parameters) {
        RenderedMail mail = templates.render(template, parameters);
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.mail().from());
            helper.setTo(email);
            helper.setSubject(mail.subject());
            helper.setText(mail.text(), mail.html());
            mailSender.send(message);
        } catch (MessagingException | MailException e) {
            meters.counter("notification.emails", "template", template, "outcome", "smtp_error").increment();
            log.warn("Could not send email {} for event {}: {}", template, sourceEventId, e.getMessage());
            throw new EmailNotSentException("SMTP failure", e);
        }
        deliveries.save(EmailDelivery.sent(sourceEventId, recipientId, email, template, clock.instant()));
        meters.counter("notification.emails", "template", template, "outcome", "sent").increment();
        // Never log the parameters: they can hold one-time secrets.
        log.info("Email {} sent for event {}", template, sourceEventId);
    }

    /** Retryable: SMTP server down or refusing for now. */
    public static class EmailNotSentException extends RuntimeException {
        public EmailNotSentException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
