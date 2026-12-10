package com.pfaPrjt.services.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import tools.jackson.databind.JsonNode;

/** README §7.3 end to end inside the service: submit, assign, review, more info, decision, closure. */
class RequestLifecycleTests extends IntegrationTestSupport {

    @Test
    void fullLifecycleWithAssignmentMoreInformationInternalNotesAndClosure() throws Exception {
        // 1. A student submits a grade appeal (handled by their own department: info) with a scan.
        JsonNode created = submitted(student, "reclamation-note", pdf("copie.pdf"));
        String id = created.at("/summary/id").asString();
        assertThat(created.at("/summary/reference").asString()).matches("DEM-\\d{4}-\\d{6}");
        assertThat(created.at("/summary/status").asString()).isEqualTo("SUBMITTED");
        assertThat(created.at("/summary/departmentCode").asString()).isEqualTo("info");
        assertThat(created.at("/summary/requester/name").asString()).isEqualTo("Salma Étudiante");
        assertThat(created.at("/attachments/0/filename").asString()).isEqualTo("copie.pdf");
        assertThat(created.at("/actions/transitions").toString()).isEqualTo("[\"CANCELLED\"]");

        // 2. The info-department manager sees it and assigns it to the agent; the agent then sees it.
        mvc.perform(get(URL).header("Authorization", bearer(infoManager)))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(agent))).andExpect(status().isNotFound());
        assign(infoManager, id, agentId).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.assignee.name").value("Amine Agent"));
        mvc.perform(get(URL + "?view=ASSIGNED_TO_ME").header("Authorization", bearer(agent)))
                .andExpect(jsonPath("$.content[0].id").value(id));

        // 3. The agent takes it into review, then asks for more information (a reason is required).
        transition(agent, id, "UNDER_REVIEW", null).andExpect(status().isOk());
        transition(agent, id, "NEED_MORE_INFORMATION", null).andExpect(status().isBadRequest());
        transition(agent, id, "NEED_MORE_INFORMATION", "Précisez le module concerné.")
                .andExpect(jsonPath("$.summary.status").value("NEED_MORE_INFORMATION"));

        // 4. An internal note is invisible to the student; the student's answer resumes the review.
        comment(agent, id, "Vérifier avec l'enseignant du module.", true).andExpect(status().isCreated());
        comment(student, id, "Il s'agit du module Bases de données.", false)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.comments.length()").value(1));
        comment(student, id, "note interne ?", true).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(agent)))
                .andExpect(jsonPath("$.comments.length()").value(2))
                .andExpect(jsonPath("$.comments[0].internal").value(true));

        // 5. Decision, then the agent attaches the answer and closes the request.
        transition(student, id, "APPROVED", null).andExpect(status().isConflict());
        transition(agent, id, "APPROVED", null).andExpect(jsonPath("$.summary.status").value("APPROVED"));
        mvc.perform(multipart(URL + "/" + id + "/attachments")
                        .file(new MockMultipartFile("file", "decision.pdf", "application/pdf", PDF))
                        .header("Authorization", bearer(agent)))
                .andExpect(status().isCreated());
        transition(agent, id, "CLOSED", null).andExpect(jsonPath("$.summary.status").value("CLOSED"))
                .andExpect(jsonPath("$.summary.closedAt").exists())
                .andExpect(jsonPath("$.actions.transitions.length()").value(0));

        // 6. Final: nothing changes any more; the student reads the whole history and gets the file.
        comment(student, id, "Merci", false).andExpect(status().isConflict());
        transition(agent, id, "UNDER_REVIEW", null).andExpect(status().isConflict());
        JsonNode detail = json.readTree(mvc.perform(get(URL + "/" + id).header("Authorization", bearer(student)))
                .andReturn().getResponse().getContentAsString());
        // SUBMITTED, UNDER_REVIEW, NEED_MORE_INFORMATION, UNDER_REVIEW (student's answer), APPROVED, CLOSED
        assertThat(detail.at("/history").size()).isEqualTo(6);
        assertThat(detail.at("/history/2/reason").asString()).isEqualTo("Précisez le module concerné.");
        assertThat(detail.at("/history/3/changedBy/id").asString()).isEqualTo(studentId.toString());
        String fileId = detail.at("/attachments/1/id").asString();
        mvc.perform(get(URL + "/" + id + "/attachments/" + fileId + "/content").header("Authorization", bearer(student)))
                .andExpect(status().isOk()).andExpect(content().bytes(PDF))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("decision.pdf")));

        assertThat(outboxTypes()).containsExactly("RequestSubmitted", "RequestAttachmentAdded", "RequestAssigned",
                "RequestStatusChanged", "RequestStatusChanged", "RequestCommentAdded", "RequestCommentAdded",
                "RequestStatusChanged", "RequestStatusChanged", "RequestAttachmentAdded", "RequestStatusChanged");
        // Events never carry comment texts.
        assertThat(String.join("", jdbc.queryForList("select payload from outbox_event", String.class)))
                .doesNotContain("Bases de données").doesNotContain("Vérifier avec");
    }

    @Test
    void takingAnUnassignedRequestAssignsTheReviewer() throws Exception {
        String id = submitted(student, "attestation-scolarite").at("/summary/id").asString();
        transition(scolariteManager, id, "UNDER_REVIEW", null)
                .andExpect(jsonPath("$.summary.assignee.id").exists());
    }

    @Test
    void theRequesterCanCancelButNotAfterADecision() throws Exception {
        String id = submitted(student, "attestation-scolarite").at("/summary/id").asString();
        transition(student, id, "CANCELLED", null).andExpect(jsonPath("$.summary.status").value("CANCELLED"));
        String other = submitted(student, "attestation-scolarite").at("/summary/id").asString();
        transition(admin, other, "REJECTED", "Demande en double.").andExpect(status().isOk());
        transition(student, other, "CANCELLED", null).andExpect(status().isConflict());
    }

    @Test
    void rejectingNeedsAReasonThatTheStudentSees() throws Exception {
        String id = submitted(student, "releve-notes").at("/summary/id").asString();
        transition(admin, id, "REJECTED", " ").andExpect(status().isBadRequest());
        transition(admin, id, "REJECTED", "Relevé déjà délivré ce mois-ci.").andExpect(status().isOk());
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(student)))
                .andExpect(jsonPath("$.history[1].reason").value("Relevé déjà délivré ce mois-ci."))
                .andExpect(jsonPath("$.summary.closedAt").exists());
    }

    @Test
    void assignmentRules() throws Exception {
        String id = submitted(student, "reclamation-note").at("/summary/id").asString();
        assign(infoManager, id, otherStudentId).andExpect(status().isBadRequest());     // not staff
        assign(infoManager, id, UUID.randomUUID()).andExpect(status().isBadRequest());  // unknown
        assign(mathManager, id, mathManagerId).andExpect(status().isNotFound());       // other department
        assign(agent, id, agentId).andExpect(status().isForbidden());                  // no request:assign
        jdbc.update("update user_directory set account_status = 'DEACTIVATED' where user_id = ?", agentId);
        assign(infoManager, id, agentId).andExpect(status().isBadRequest());           // deactivated
        assign(infoManager, id, infoManagerId).andExpect(status().isOk());
        assign(infoManager, id, null).andExpect(jsonPath("$.summary.assignee").doesNotExist());
        mvc.perform(get(URL + "/staff").header("Authorization", bearer(infoManager)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Inès Responsable"));
    }
}
