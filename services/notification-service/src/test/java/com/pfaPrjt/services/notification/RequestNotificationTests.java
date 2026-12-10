package com.pfaPrjt.services.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.node.ObjectNode;

/** request.events -> in-app notifications for the requester and the assignee (README §7.3 step 6). */
class RequestNotificationTests extends IntegrationTestSupport {

    private final UUID requestId = UUID.randomUUID();
    private final UUID studentId = aliceId;
    private final UUID agentId = bobId;

    private ObjectNode base() {
        ObjectNode p = payload();
        p.put("requestId", requestId.toString());
        p.put("reference", "DEM-2026-000042");
        p.put("typeCode", "reclamation-note");
        p.put("typeLabel", "Réclamation de note");
        p.put("requesterId", studentId.toString());
        p.put("departmentCode", "info");
        p.put("assigneeId", agentId.toString());
        return p;
    }

    private List<String> titles(UUID user) {
        return jdbc.queryForList("select title from notification where recipient_id = ? order by created_at",
                String.class, user);
    }

    private boolean processed(UUID eventId) {
        return jdbc.queryForObject("select count(*) from processed_event where event_id = ?", Integer.class,
                eventId) == 1;
    }

    @Test
    void requesterAndAssigneeAreToldWhatConcernsThem() throws Exception {
        ObjectNode submitted = base();
        submitted.putNull("assigneeId");
        submitted.put("submittedBy", studentId.toString());
        publish("request.events", requestId.toString(), "RequestSubmitted", submitted);

        ObjectNode assigned = base();
        assigned.put("assignedBy", UUID.randomUUID().toString());
        publish("request.events", requestId.toString(), "RequestAssigned", assigned);

        ObjectNode moreInfo = base();
        moreInfo.put("fromStatus", "UNDER_REVIEW");
        moreInfo.put("toStatus", "NEED_MORE_INFORMATION");
        moreInfo.put("reason", "Précisez le module.");
        moreInfo.put("changedBy", agentId.toString());
        publish("request.events", requestId.toString(), "RequestStatusChanged", moreInfo);

        ObjectNode internal = base();
        internal.put("internal", true);
        internal.put("addedBy", agentId.toString());
        UUID internalEvent = publish("request.events", requestId.toString(), "RequestCommentAdded", internal);

        ObjectNode reply = base();
        reply.put("internal", false);
        reply.put("addedBy", studentId.toString());
        publish("request.events", requestId.toString(), "RequestCommentAdded", reply);

        ObjectNode resumed = base();     // the student's reply resumes the review: no extra notification
        resumed.put("fromStatus", "NEED_MORE_INFORMATION");
        resumed.put("toStatus", "UNDER_REVIEW");
        resumed.put("changedBy", studentId.toString());
        UUID last = publish("request.events", requestId.toString(), "RequestStatusChanged", resumed);

        await().atMost(Duration.ofSeconds(20)).until(() -> processed(last));
        assertThat(processed(internalEvent)).isTrue();
        assertThat(titles(studentId)).containsExactly("Demande enregistrée",
                "Demande DEM-2026-000042 en attente d'informations de votre part");
        assertThat(jdbc.queryForObject("select body from notification where recipient_id = ? and title like 'Demande DEM%'",
                String.class, studentId)).contains("Motif : Précisez le module.");
        assertThat(titles(agentId)).containsExactly("Nouvelle demande assignée", "Nouveau message du demandeur");
        assertThat(jdbc.queryForList("select distinct link from notification", String.class))
                .containsExactly("/requests/" + requestId);
    }

    @Test
    void nobodyIsNotifiedOfTheirOwnActionAndCancellationReachesTheAssignee() throws Exception {
        ObjectNode selfAssigned = base();
        selfAssigned.put("assignedBy", agentId.toString());
        publish("request.events", requestId.toString(), "RequestAssigned", selfAssigned);
        ObjectNode cancelled = base();
        cancelled.put("fromStatus", "UNDER_REVIEW");
        cancelled.put("toStatus", "CANCELLED");
        cancelled.put("changedBy", studentId.toString());
        UUID last = publish("request.events", requestId.toString(), "RequestStatusChanged", cancelled);
        await().atMost(Duration.ofSeconds(20)).until(() -> processed(last));
        assertThat(titles(agentId)).containsExactly("Demande annulée");
        assertThat(titles(studentId)).isEmpty();
    }
}
