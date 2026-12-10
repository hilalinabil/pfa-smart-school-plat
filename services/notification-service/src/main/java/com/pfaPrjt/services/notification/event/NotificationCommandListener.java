package com.pfaPrjt.services.notification.event;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.notification.service.EmailService;

import tools.jackson.databind.JsonNode;

/**
 * {@code notification.commands} (contracts/events/notification.commands.md): sends the requested
 * email. SMTP failures are retried with back-off, then the command goes to
 * {@code notification.commands.notification-service.dlt}.
 */
@Component
public class NotificationCommandListener {

    private final EventDispatcher dispatcher;
    private final EmailService emails;

    public NotificationCommandListener(EventDispatcher dispatcher, EmailService emails) {
        this.dispatcher = dispatcher;
        this.emails = emails;
    }

    @KafkaListener(topics = Topics.NOTIFICATION_COMMANDS, groupId = "${spring.application.name}")
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        dispatcher.dispatch(record, envelope -> {
            if (!"NotificationRequested".equals(envelope.eventType())) {
                return;
            }
            JsonNode payload = envelope.payload();
            String channel = Payloads.text(payload, "channel");
            if (!"EMAIL".equals(channel)) {
                throw new IllegalArgumentException("Unsupported channel " + channel);
            }
            emails.send(envelope.eventId(), Payloads.uuid(payload, "recipientUserId"),
                    Payloads.text(payload, "recipientEmail"), Payloads.text(payload, "template"),
                    parameters(payload.get("parameters")));
        });
    }

    private static Map<String, String> parameters(JsonNode node) {
        Map<String, String> values = new LinkedHashMap<>();
        if (node != null && node.isObject()) {
            node.properties().forEach(e -> values.put(e.getKey(), e.getValue().isNull() ? null : e.getValue().asString()));
        }
        return values;
    }
}
