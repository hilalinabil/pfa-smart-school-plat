package com.pfaPrjt.services.document;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Search, metadata update, versions, access change and logical deletion. */
class DocumentManagementTests extends IntegrationTestSupport {

    @Test
    void searchReturnsOnlyReadableDocumentsAndAppliesFilters() throws Exception {
        uploadedId(manager, TestFiles.file("Règlement des examens.pdf", TestFiles.pdf()), "PUBLIC", null);
        uploadedId(manager, TestFiles.file("Guide bibliothèque.txt", TestFiles.text()), "PUBLIC", "info");
        uploadedId(manager, TestFiles.file("Procédure interne scolarité.txt", TestFiles.text()), "RESTRICTED", "scolarite");
        uploadedId(manager, TestFiles.file("Guide enseignants info.txt", TestFiles.text()), "RESTRICTED", "info");

        // Student: public only.
        mvc.perform(get(URL).header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].visibility", contains("PUBLIC", "PUBLIC")))
                .andExpect(jsonPath("$.content[0].currentVersion.number").value(1));
        // Staff of scolarite: public + their restricted one.
        String scolarite = TestTokens.scopedToken(UUID.randomUUID(), List.of("scolarite"),
                "document:read:public", "document:read:restricted");
        mvc.perform(get(URL).header("Authorization", bearer(scolarite)))
                .andExpect(jsonPath("$.content[*].title", containsInAnyOrder("Règlement des examens",
                        "Guide bibliothèque", "Procédure interne scolarité")));
        // Unscoped manager: everything.
        mvc.perform(get(URL).header("Authorization", bearer(manager))).andExpect(jsonPath("$.totalElements").value(4));

        // Filters: text (case-insensitive, in title or description), department, visibility, paging.
        mvc.perform(get(URL).param("q", "GUIDE").header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get(URL).param("department", "info").param("visibility", "RESTRICTED")
                        .header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.content[*].title", contains("Guide enseignants info")));
        mvc.perform(get(URL).param("q", "100%_").header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(URL).param("size", "1").param("page", "1").header("Authorization", bearer(manager)))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalPages").value(4));
        mvc.perform(get(URL).param("size", "500").header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void metadataCanBeUpdatedWithDocumentUpdate() throws Exception {
        String id = uploadedId(manager, TestFiles.file("Ancien titre.pdf", TestFiles.pdf()), "PUBLIC", null);

        mvc.perform(put(URL + "/" + id).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("title", "Nouveau titre", "description", "Mise à jour",
                                "categoryCode", "formulaires"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Nouveau titre"))
                .andExpect(jsonPath("$.category.code").value("formulaires"))
                .andExpect(jsonPath("$.updatedBy").value(managerId.toString()));

        mvc.perform(put(URL + "/" + id).header("Authorization", bearer(student)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("title", "x", "categoryCode", "formulaires"))))
                .andExpect(status().isForbidden());
        mvc.perform(put(URL + "/" + id).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("title", "x", "categoryCode", "nope"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aNewVersionBecomesCurrentAndOldVersionsStayAvailable() throws Exception {
        String id = uploadedId(manager, TestFiles.file("Calendrier.txt", TestFiles.text()), "PUBLIC", null);
        jdbc.update("update document set indexing_status = 'INDEXED' where id = ?", UUID.fromString(id));

        mvc.perform(multipart(URL + "/" + id + "/versions").file(TestFiles.file("Calendrier v2.pdf", TestFiles.pdf()))
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentVersion.number").value(2))
                .andExpect(jsonPath("$.currentVersion.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.indexingStatus").value("PENDING"));

        mvc.perform(get(URL + "/" + id + "/versions").header("Authorization", bearer(student)))
                .andExpect(jsonPath("$[*].number", contains(2, 1)))
                .andExpect(jsonPath("$[*].filename", contains("Calendrier v2.pdf", "Calendrier.txt")));
        mvc.perform(get(URL + "/" + id + "/content").header("Authorization", bearer(student)))
                .andExpect(content().bytes(TestFiles.pdf()));
        mvc.perform(get(URL + "/" + id + "/versions/1/content").header("Authorization", bearer(student)))
                .andExpect(content().bytes(TestFiles.text()));
        mvc.perform(get(URL + "/" + id + "/versions/3/content").header("Authorization", bearer(student)))
                .andExpect(status().isNotFound());

        mvc.perform(multipart(URL + "/" + id + "/versions").file(TestFiles.file("x.pdf", TestFiles.pdf()))
                        .header("Authorization", bearer(student)))
                .andExpect(status().isForbidden());
    }

    @Test
    void accessChangesNeedManageAccessOnBothDepartments() throws Exception {
        String id = uploadedId(manager, TestFiles.file("Note interne.txt", TestFiles.text()), "RESTRICTED", "info");
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(student))).andExpect(status().isNotFound());

        // An info-scoped manager cannot move it to math.
        String infoManager = TestTokens.scopedToken(UUID.randomUUID(), List.of("info"),
                "document:read:restricted", "document:manage-access");
        mvc.perform(put(URL + "/" + id + "/access").header("Authorization", bearer(infoManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("visibility", "RESTRICTED", "departmentCode", "math"))))
                .andExpect(status().isForbidden());

        // ...but can publish it, and then students see it.
        mvc.perform(put(URL + "/" + id + "/access").header("Authorization", bearer(infoManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("visibility", "PUBLIC", "departmentCode", "info"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibility").value("PUBLIC"));
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(student))).andExpect(status().isOk());

        // document:update alone is not enough to change access.
        String editor = TestTokens.token(UUID.randomUUID(), "document:read:restricted", "document:update");
        mvc.perform(put(URL + "/" + id + "/access").header("Authorization", bearer(editor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("visibility", "RESTRICTED"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void deletionHidesTheDocumentButKeepsItsData() throws Exception {
        String id = uploadedId(manager, TestFiles.file("Obsolète.pdf", TestFiles.pdf()), "PUBLIC", null);

        mvc.perform(delete(URL + "/" + id).header("Authorization", bearer(student))).andExpect(status().isForbidden());
        mvc.perform(delete(URL + "/" + id).header("Authorization", bearer(manager))).andExpect(status().isNoContent());

        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(manager))).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/" + id + "/content").header("Authorization", bearer(manager)))
                .andExpect(status().isNotFound());
        mvc.perform(get(URL).header("Authorization", bearer(manager))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(delete(URL + "/" + id).header("Authorization", bearer(manager))).andExpect(status().isNotFound());

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForMap(
                "select status, deleted_by from document where id = ?", UUID.fromString(id)))
                .containsEntry("status", "DELETED").containsEntry("deleted_by", managerId);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "select count(*) from document_version where document_id = ?", Integer.class, UUID.fromString(id)))
                .isEqualTo(1);
    }
}
