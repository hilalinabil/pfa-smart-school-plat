package com.pfaPrjt.services.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

/** Who sees what (README §8.1), input validation, request types and files. */
class RequestAccessTests extends IntegrationTestSupport {

    @Test
    void eachRoleSeesExactlyItsScope() throws Exception {
        String appeal = submitted(student, "reclamation-note").at("/summary/id").asString();      // info
        String certificate = submitted(student, "attestation-scolarite").at("/summary/id").asString(); // scolarite
        submitted(otherStudent, "attestation-scolarite");

        mvc.perform(get(URL).header("Authorization", bearer(student))).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get(URL + "/" + appeal).header("Authorization", bearer(otherStudent)))
                .andExpect(status().isNotFound());
        mvc.perform(get(URL).header("Authorization", bearer(infoManager)))
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].id").value(appeal));
        mvc.perform(get(URL).header("Authorization", bearer(scolariteManager)))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get(URL + "/" + certificate).header("Authorization", bearer(mathManager)))
                .andExpect(status().isNotFound());
        mvc.perform(get(URL).header("Authorization", bearer(agent))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(URL).header("Authorization", bearer(admin))).andExpect(jsonPath("$.totalElements").value(3));
        // A department permission without any department in the token gives nothing.
        String unscoped = TestTokens.token(UUID.randomUUID(), MANAGER);
        mvc.perform(get(URL).header("Authorization", bearer(unscoped))).andExpect(jsonPath("$.totalElements").value(0));
        // Filters.
        mvc.perform(get(URL + "?typeCode=attestation-scolarite&unassigned=true").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get(URL + "?status=CLOSED").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void readersWhoCannotActGet403AndOthers404() throws Exception {
        String id = submitted(student, "reclamation-note").at("/summary/id").asString();
        transition(otherStudent, id, "CANCELLED", null).andExpect(status().isNotFound());
        String readOnly = TestTokens.scopedToken(UUID.randomUUID(), List.of("info"), "request:read:department");
        transition(readOnly, id, "UNDER_REVIEW", null).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        submit(agent, "attestation-scolarite").andExpect(status().isForbidden());   // no request:create
    }

    @Test
    void submissionIsValidated() throws Exception {
        submit(student, "convention-stage").andExpect(status().isBadRequest())          // needs a file
                .andExpect(jsonPath("$.message").value("This request type needs at least one attachment."));
        submit(student, "convention-stage", pdf("convention.pdf")).andExpect(status().isCreated());
        submit(student, "nope").andExpect(status().isBadRequest());
        jdbc.update("update request_type set active = false where code = 'releve-notes'");
        submit(student, "releve-notes").andExpect(status().isBadRequest());
        mvc.perform(multipart(URL).param("typeCode", "attestation-scolarite").param("subject", "")
                .param("description", "x").header("Authorization", bearer(student))).andExpect(status().isBadRequest());
    }

    @Test
    void filesAreCheckedByContent() throws Exception {
        submit(student, "convention-stage", new MockMultipartFile("files", "virus.pdf", "application/pdf",
                "MZ this is not a pdf".getBytes())).andExpect(status().isUnsupportedMediaType());
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13};
        submit(student, "convention-stage", new MockMultipartFile("files", "scan.pdf", "application/pdf", png))
                .andExpect(status().isBadRequest());   // name says PDF, content is PNG
        submit(student, "convention-stage", new MockMultipartFile("files", "../../etc/scan", "image/png", png))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.attachments[0].filename").value("scan.png"));
        assertThat(jdbc.queryForObject("select count(*) from request_attachment", Integer.class)).isEqualTo(1);
    }

    @Test
    void requestTypesAreListedAndManagedByAdministrators() throws Exception {
        mvc.perform(get(URL + "/types").header("Authorization", bearer(student)))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].code").value("attestation-scolarite"));
        String body = """
                {"code":"duplicata-carte","details":{"label":"Duplicata de carte étudiant","description":"Carte perdue",
                 "handlingDepartment":"scolarite","requiresAttachment":false,"active":true,"sortOrder":60}}""";
        mvc.perform(post(URL + "/types").header("Authorization", bearer(student))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post(URL + "/types").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mvc.perform(post(URL + "/types").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        submit(student, "duplicata-carte").andExpect(status().isCreated());
    }
}
