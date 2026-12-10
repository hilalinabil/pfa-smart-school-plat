package com.pfaPrjt.services.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import tools.jackson.databind.node.ObjectNode;

/** Domain events -> in-app notifications, and the /api/v1/notifications API. */
class InAppNotificationTests extends IntegrationTestSupport {

    private int notifications(UUID userId) {
        return jdbc.queryForObject("select count(*) from notification where recipient_id = ?", Integer.class, userId);
    }

    private boolean processed(UUID eventId) {
        return jdbc.queryForObject("select count(*) from processed_event where event_id = ?", Integer.class,
                eventId) == 1;
    }

    private UUID activated(UUID userId) throws Exception {
        ObjectNode p = payload();
        p.put("userId", userId.toString());
        p.put("activatedAt", "2026-12-10T09:00:00Z");
        return publish("identity.events", userId.toString(), "AccountActivated", p);
    }

    @Test
    void accountActivationGivesAWelcomeNotificationVisibleOnlyToItsRecipient() throws Exception {
        activated(aliceId);
        await().atMost(Duration.ofSeconds(20)).until(() -> notifications(aliceId) == 1);

        mvc.perform(get(URL).header("Authorization", bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].category").value("ACCOUNT"))
                .andExpect(jsonPath("$.content[0].title").value("Bienvenue sur la plateforme"))
                .andExpect(jsonPath("$.content[0].readAt").doesNotExist());
        mvc.perform(get(URL + "/unread-count").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.unread").value(1));

        String id = jdbc.queryForObject("select id::text from notification where recipient_id = ?", String.class,
                aliceId);
        mvc.perform(get(URL).header("Authorization", bearer(bob))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(post(URL + "/" + id + "/read").header("Authorization", bearer(bob)))
                .andExpect(status().isNotFound());

        mvc.perform(post(URL + "/" + id + "/read").header("Authorization", bearer(alice)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readAt").exists());
        mvc.perform(get(URL + "/unread-count").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void roleChangesByAnAdministratorAreNotifiedButNotTheInitialRoles() throws Exception {
        ObjectNode initial = payload();
        initial.put("userId", aliceId.toString());
        initial.put("roleName", "Étudiant");
        initial.putNull("scope");
        initial.put("assignedBy", UUID.randomUUID().toString());   // the admin who registered the user
        initial.put("initial", true);
        UUID first = publish("identity.events", aliceId.toString(), "RoleAssigned", initial);

        ObjectNode byAdmin = payload();
        byAdmin.put("userId", aliceId.toString());
        byAdmin.put("roleName", "Responsable pédagogique");
        byAdmin.putObject("scope").put("type", "department").put("value", "INFO");
        byAdmin.put("assignedBy", UUID.randomUUID().toString());
        publish("identity.events", aliceId.toString(), "RoleAssigned", byAdmin);

        await().atMost(Duration.ofSeconds(20)).until(() -> notifications(aliceId) == 1);
        assertThat(processed(first)).isTrue();
        assertThat(jdbc.queryForObject("select body from notification where recipient_id = ?", String.class, aliceId))
                .contains("Responsable pédagogique").contains("département INFO");
    }

    @Test
    void indexingResultIsNotifiedToWhoeverUploaded() throws Exception {
        UUID documentId = UUID.randomUUID();
        ObjectNode requested = payload();
        requested.put("documentId", documentId.toString());
        requested.put("versionNumber", 2);
        requested.put("title", "Règlement des examens");
        requested.put("requestedBy", aliceId.toString());
        publish("document.events", documentId.toString(), "DocumentProcessingRequested", requested);
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.queryForObject("select count(*) from indexing_request", Integer.class) == 1);

        ObjectNode failed = payload();
        failed.put("documentId", documentId.toString());
        failed.put("versionNumber", 2);
        failed.put("reason", "No extractable text (scanned image?)");
        failed.put("retryable", false);
        publish("document.processing.results", documentId.toString(), "DocumentProcessingFailed", failed);

        await().atMost(Duration.ofSeconds(20)).until(() -> notifications(aliceId) == 1);
        mvc.perform(get(URL).header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.content[0].category").value("DOCUMENT_INDEXING"))
                .andExpect(jsonPath("$.content[0].title").value("Échec de l'indexation"))
                .andExpect(jsonPath("$.content[0].link").value("/documents/" + documentId));
        assertThat(jdbc.queryForObject("select count(*) from indexing_request", Integer.class)).isZero();
    }

    @Test
    void aMutedCategoryCreatesNoNotification() throws Exception {
        mvc.perform(put(URL + "/preferences").header("Authorization", bearer(alice))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"preferences\":[{\"category\":\"ACCOUNT\",\"enabled\":false}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferences[?(@.category=='ACCOUNT')].enabled").value(false))
                .andExpect(jsonPath("$.preferences[?(@.category=='DOCUMENT_INDEXING')].enabled").value(true));

        UUID event = activated(aliceId);
        await().atMost(Duration.ofSeconds(20)).until(() -> processed(event));
        assertThat(notifications(aliceId)).isZero();

        mvc.perform(put(URL + "/preferences").header("Authorization", bearer(alice))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"preferences\":[{\"category\":\"NOPE\",\"enabled\":false}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void readAllAndPagingAndUnreadFilter() throws Exception {
        activated(aliceId);
        ObjectNode revoked = payload();
        revoked.put("userId", aliceId.toString());
        revoked.put("roleName", "Agent administratif");
        revoked.putNull("scope");
        publish("identity.events", aliceId.toString(), "RoleRevoked", revoked);
        await().atMost(Duration.ofSeconds(20)).until(() -> notifications(aliceId) == 2);

        mvc.perform(get(URL + "?size=1").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(post(URL + "/read-all").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.updated").value(2));
        mvc.perform(get(URL + "?unreadOnly=true").header("Authorization", bearer(alice)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void malformedEventsDoNotBlockTheFollowingOnes() throws Exception {
        kafka.send("identity.events", aliceId.toString(), "{not json").get();
        ObjectNode missing = payload();   // no userId
        publish("identity.events", aliceId.toString(), "AccountActivated", missing);
        activated(aliceId);
        await().atMost(Duration.ofSeconds(20)).until(() -> notifications(aliceId) == 1);
    }

    @Test
    void unauthenticatedCallsAreRejected() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", bearer(TestTokens.expiredToken(aliceId))))
                .andExpect(status().isUnauthorized());
    }
}
