package com.pfaPrjt.services.document;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Categories: seeded list, creation with document:update, validation, and token checks. */
class CategoryTests extends IntegrationTestSupport {

    private static final String URL = "/api/v1/documents/categories";

    @Test
    void anyReaderSeesTheSeededCategories() throws Exception {
        mvc.perform(get(URL).header("Authorization", bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(SEEDED_CATEGORIES)))
                .andExpect(jsonPath("$[*].code", hasItem("reglements")))
                .andExpect(jsonPath("$[*].name", hasItem("Vie étudiante")));
    }

    @Test
    void requestsWithoutAValidTokenAreRejected() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Missing, invalid or expired access token."));
        mvc.perform(get(URL).header("Authorization", bearer(TestTokens.expiredToken(studentId, STUDENT_PERMISSIONS))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization",
                        bearer(TestTokens.tokenFromOtherIssuer(studentId, STUDENT_PERMISSIONS))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(URL).header("Authorization", bearer(TestTokens.token(UUID.randomUUID(), "assistant:use"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void staffWithDocumentUpdateCreateCategories() throws Exception {
        mvc.perform(post(URL).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "stages", "name", "Stages", "description", "Stages et PFE"))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", URL + "/stages"))
                .andExpect(jsonPath("$.name").value("Stages"));

        mvc.perform(get(URL).header("Authorization", bearer(student)))
                .andExpect(jsonPath("$", hasSize(SEEDED_CATEGORIES + 1)));
    }

    @Test
    void creationIsRefusedWithoutPermissionOrWithBadData() throws Exception {
        mvc.perform(post(URL).header("Authorization", bearer(student)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "stages", "name", "Stages"))))
                .andExpect(status().isForbidden());

        mvc.perform(post(URL).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "Bad Code!", "name", "Stages"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("code"));

        // Same code, or same name in another case, as a seeded category.
        mvc.perform(post(URL).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "reglements", "name", "Autre"))))
                .andExpect(status().isConflict());
        mvc.perform(post(URL).header("Authorization", bearer(manager)).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("code", "autre", "name", "RÈGLEMENTS"))))
                .andExpect(status().isConflict());
    }
}
