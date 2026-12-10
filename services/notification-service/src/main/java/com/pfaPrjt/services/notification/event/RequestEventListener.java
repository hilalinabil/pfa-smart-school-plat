package com.pfaPrjt.services.notification.event;

import static com.pfaPrjt.services.notification.event.Payloads.optionalText;
import static com.pfaPrjt.services.notification.event.Payloads.text;
import static com.pfaPrjt.services.notification.event.Payloads.uuid;

import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.notification.entity.NotificationCategory;
import com.pfaPrjt.services.notification.service.InAppNotifier;

import tools.jackson.databind.JsonNode;

/**
 * README §7.3 step 6: notifies the requester and the assigned staff of what happens to a request
 * (contracts/events/request.events.md). Nobody is notified of their own action, and internal
 * comments notify nobody (the requester must not learn they exist).
 */
@Component
public class RequestEventListener {

    private static final Map<String, String> STATUS_LABELS = Map.of(
            "SUBMITTED", "soumise",
            "UNDER_REVIEW", "en cours d'examen",
            "NEED_MORE_INFORMATION", "en attente d'informations de votre part",
            "APPROVED", "acceptée",
            "REJECTED", "refusée",
            "CLOSED", "clôturée",
            "CANCELLED", "annulée");

    private final EventDispatcher dispatcher;
    private final InAppNotifier notifier;

    public RequestEventListener(EventDispatcher dispatcher, InAppNotifier notifier) {
        this.dispatcher = dispatcher;
        this.notifier = notifier;
    }

    @KafkaListener(topics = Topics.REQUEST_EVENTS, groupId = "${spring.application.name}")
    @Transactional
    public void onMessage(ConsumerRecord<String, String> record) {
        dispatcher.dispatch(record, envelope -> {
            JsonNode p = envelope.payload();
            UUID eventId = envelope.eventId();
            switch (envelope.eventType()) {
                case "RequestSubmitted" -> notify(uuid(p, "requesterId"), null, "Demande enregistrée",
                        "Votre demande " + ref(p) + " a bien été enregistrée. Vous serez prévenu(e) de son avancement.",
                        p, eventId);
                case "RequestAssigned" -> {
                    UUID assignee = optionalUuid(p, "assigneeId");
                    notify(assignee, optionalUuid(p, "assignedBy"), "Nouvelle demande assignée",
                            "La demande " + ref(p) + " vous a été assignée.", p, eventId);
                }
                case "RequestStatusChanged" -> statusChanged(p, eventId);
                case "RequestCommentAdded" -> {
                    if (!p.path("internal").asBoolean(false)) {
                        UUID author = uuid(p, "addedBy");
                        UUID requester = uuid(p, "requesterId");
                        if (author.equals(requester)) {
                            notify(optionalUuid(p, "assigneeId"), author, "Nouveau message du demandeur",
                                    "Le demandeur a écrit sur la demande " + ref(p) + ".", p, eventId);
                        } else {
                            notify(requester, author, "Nouveau message sur votre demande",
                                    "Un nouveau message a été ajouté à votre demande " + ref(p) + ".", p, eventId);
                        }
                    }
                }
                default -> {
                    // RequestAttachmentAdded and future types: no notification
                }
            }
        });
    }

    private void statusChanged(JsonNode p, UUID eventId) {
        UUID requester = uuid(p, "requesterId");
        UUID changedBy = uuid(p, "changedBy");
        String to = text(p, "toStatus");
        if (!changedBy.equals(requester)) {
            String reason = optionalText(p, "reason");
            notify(requester, changedBy, "Demande " + text(p, "reference") + " " + STATUS_LABELS.getOrDefault(to, to),
                    "Votre demande " + ref(p) + " est maintenant " + STATUS_LABELS.getOrDefault(to, to) + "."
                            + (reason == null ? "" : " Motif : " + reason),
                    p, eventId);
        } else if ("CANCELLED".equals(to)) {
            notify(optionalUuid(p, "assigneeId"), changedBy, "Demande annulée",
                    "Le demandeur a annulé la demande " + ref(p) + ".", p, eventId);
        }
        // NEED_MORE_INFORMATION -> UNDER_REVIEW by the requester comes with their comment,
        // already notified as "Nouveau message du demandeur".
    }

    private void notify(UUID recipient, UUID actor, String title, String body, JsonNode p, UUID eventId) {
        if (recipient != null && !recipient.equals(actor)) {
            notifier.notify(recipient, NotificationCategory.REQUEST, title, body,
                    "/requests/" + text(p, "requestId"), eventId);
        }
    }

    private static String ref(JsonNode p) {
        return text(p, "reference") + " (" + text(p, "typeLabel") + ")";
    }

    private static UUID optionalUuid(JsonNode p, String field) {
        String value = optionalText(p, field);
        return value == null ? null : UUID.fromString(value);
    }
}
