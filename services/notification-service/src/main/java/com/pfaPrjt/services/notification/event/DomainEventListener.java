package com.pfaPrjt.services.notification.event;

import static com.pfaPrjt.services.notification.event.Payloads.integer;
import static com.pfaPrjt.services.notification.event.Payloads.optionalText;
import static com.pfaPrjt.services.notification.event.Payloads.text;
import static com.pfaPrjt.services.notification.event.Payloads.uuid;

import java.time.Clock;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.notification.entity.IndexingRequest;
import com.pfaPrjt.services.notification.entity.NotificationCategory;
import com.pfaPrjt.services.notification.repository.IndexingRequestRepository;
import com.pfaPrjt.services.notification.service.InAppNotifier;

import tools.jackson.databind.JsonNode;

/**
 * In-app notifications derived from domain events. Event types not listed are ignored (tolerant
 * reader). Texts are French, like the rest of the user interface.
 *
 * <table>
 * <tr><td>{@code AccountActivated}</td><td>welcome message</td></tr>
 * <tr><td>{@code RoleAssigned} (not the initial roles) / {@code RoleRevoked}</td><td>role change</td></tr>
 * <tr><td>{@code DocumentProcessingRequested}</td><td>remembers who asked (no notification)</td></tr>
 * <tr><td>{@code DocumentIndexed} / {@code DocumentProcessingFailed}</td><td>tells that person</td></tr>
 * </table>
 */
@Component
public class DomainEventListener {

    private static final Logger log = LoggerFactory.getLogger(DomainEventListener.class);

    private final EventDispatcher dispatcher;
    private final InAppNotifier notifier;
    private final IndexingRequestRepository indexingRequests;
    private final Clock clock;

    public DomainEventListener(EventDispatcher dispatcher, InAppNotifier notifier,
            IndexingRequestRepository indexingRequests, Clock clock) {
        this.dispatcher = dispatcher;
        this.notifier = notifier;
        this.indexingRequests = indexingRequests;
        this.clock = clock;
    }

    @KafkaListener(topics = Topics.IDENTITY_EVENTS, groupId = "${spring.application.name}")
    @Transactional
    public void onIdentityEvent(ConsumerRecord<String, String> record) {
        dispatcher.dispatch(record, envelope -> {
            JsonNode p = envelope.payload();
            switch (envelope.eventType()) {
                case "AccountActivated" -> notifier.notify(uuid(p, "userId"), NotificationCategory.ACCOUNT,
                        "Bienvenue sur la plateforme",
                        "Votre compte est activé. Vous pouvez consulter les documents de l'université, "
                                + "poser vos questions à l'assistant et suivre vos demandes.",
                        null, envelope.eventId());
                case "RoleAssigned" -> {
                    if (!p.path("initial").asBoolean(false)) {   // not the roles given at registration
                        notifier.notify(uuid(p, "userId"), NotificationCategory.ACCOUNT,
                                "Nouveau rôle : " + text(p, "roleName"),
                                "Le rôle « " + text(p, "roleName") + " »" + scope(p)
                                        + " vous a été attribué. Il prendra effet à votre prochaine connexion.",
                                null, envelope.eventId());
                    }
                }
                case "RoleRevoked" -> notifier.notify(uuid(p, "userId"), NotificationCategory.ACCOUNT,
                        "Rôle retiré : " + text(p, "roleName"),
                        "Le rôle « " + text(p, "roleName") + " »" + scope(p) + " vous a été retiré.",
                        null, envelope.eventId());
                default -> log.trace("{} not used by this service", envelope.eventType());
            }
        });
    }

    @KafkaListener(topics = Topics.DOCUMENT_EVENTS, groupId = "${spring.application.name}")
    @Transactional
    public void onDocumentEvent(ConsumerRecord<String, String> record) {
        dispatcher.dispatch(record, envelope -> {
            if ("DocumentProcessingRequested".equals(envelope.eventType())) {
                JsonNode p = envelope.payload();
                indexingRequests.save(new IndexingRequest(uuid(p, "documentId"), integer(p, "versionNumber"),
                        uuid(p, "requestedBy"), text(p, "title"), clock.instant()));
            }
        });
    }

    @KafkaListener(topics = Topics.PROCESSING_RESULTS, groupId = "${spring.application.name}")
    @Transactional
    public void onProcessingResult(ConsumerRecord<String, String> record) {
        dispatcher.dispatch(record, envelope -> {
            boolean indexed = "DocumentIndexed".equals(envelope.eventType());
            if (!indexed && !"DocumentProcessingFailed".equals(envelope.eventType())) {
                return;
            }
            JsonNode p = envelope.payload();
            UUID documentId = uuid(p, "documentId");
            int version = integer(p, "versionNumber");
            IndexingRequest.Key key = new IndexingRequest.Key(documentId, version);
            indexingRequests.findById(key).ifPresentOrElse(request -> {
                String doc = "« " + request.getTitle() + " » (version " + version + ")";
                String link = "/documents/" + documentId;
                if (indexed) {
                    notifier.notify(request.getRequestedBy(), NotificationCategory.DOCUMENT_INDEXING,
                            "Document prêt pour l'assistant",
                            doc + " est indexé : l'assistant peut maintenant s'en servir pour répondre.",
                            link, envelope.eventId());
                } else {
                    boolean retryable = p.path("retryable").asBoolean(false);
                    notifier.notify(request.getRequestedBy(), NotificationCategory.DOCUMENT_INDEXING,
                            "Échec de l'indexation",
                            doc + " n'a pas pu être indexé : " + text(p, "reason") + "."
                                    + (retryable ? " Vous pouvez le soumettre à nouveau plus tard."
                                            : " Vérifiez le fichier (un document numérisé sans texte ne peut pas"
                                                    + " être indexé)."),
                            link, envelope.eventId());
                }
                indexingRequests.delete(request);
            }, () -> log.debug("No known requester for {} v{} (requested before this service started)",
                    documentId, version));
        });
    }

    private static String scope(JsonNode p) {
        JsonNode scope = p.get("scope");
        String department = scope == null || scope.isNull() ? null : optionalText(scope, "value");
        return department == null ? "" : " (département " + department + ")";
    }
}
