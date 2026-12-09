package com.pfaPrjt.services.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Conversation management: ownership, permissions, validation. */
class ConversationApiTests extends IntegrationTestSupport {

    @Test
    void createWithAndWithoutTitle() throws Exception {
        mvc.perform(post(URL).header("Authorization", bearer(alice)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("title", "  Examens  "))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith(URL + "/")))
                .andExpect(jsonPath("$.title").value("Examens"))
                .andExpect(jsonPath("$.messageCount").value(0));
        // No body at all is accepted too.
        mvc.perform(post(URL).header("Authorization", bearer(alice)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Nouvelle conversation"));
    }

    @Test
    void listShowsOnlyOwnConversationsMostRecentFirst() throws Exception {
        createConversation(alice, "Première");
        createConversation(alice, "Deuxième");
        createConversation(bob, "Celle de Bob");

        mvc.perform(get(URL).header("Authorization", bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Deuxième"))
                .andExpect(jsonPath("$.content[1].title").value("Première"));
    }

    @Test
    void anotherUsersConversationIsNotFound() throws Exception {
        UUID id = conversationId(alice);

        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(bob))).andExpect(status().isNotFound());
        mvc.perform(patch(URL + "/" + id).header("Authorization", bearer(bob)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("title", "Volée")))).andExpect(status().isNotFound());
        mvc.perform(delete(URL + "/" + id).header("Authorization", bearer(bob))).andExpect(status().isNotFound());
        ask(bob, id, "Quand ont lieu les examens ?").andExpect(status().isNotFound());

        assertThat(AI.received()).as("the AI Service is not called for someone else's conversation").isEmpty();
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(alice)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Nouvelle conversation"));
    }

    @Test
    void renameAndDelete() throws Exception {
        UUID id = conversationId(alice);

        mvc.perform(patch(URL + "/" + id).header("Authorization", bearer(alice))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("title", "Inscriptions"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Inscriptions"));
        mvc.perform(delete(URL + "/" + id).header("Authorization", bearer(alice))).andExpect(status().isNoContent());
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(alice))).andExpect(status().isNotFound());
    }

    @Test
    void requiresTokenAndAssistantPermission() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get(URL).header("Authorization", bearer(TestTokens.expiredToken(aliceId, STUDENT_PERMISSIONS))))
                .andExpect(status().isUnauthorized());
        String noAssistant = TestTokens.token(aliceId, "document:read:public");
        mvc.perform(get(URL).header("Authorization", bearer(noAssistant))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action."));
    }

    @Test
    void validation() throws Exception {
        UUID id = conversationId(alice);

        mvc.perform(post(URL).header("Authorization", bearer(alice)).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("title", "x".repeat(201))))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        mvc.perform(patch(URL + "/" + id).header("Authorization", bearer(alice))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("title", " "))))
                .andExpect(status().isBadRequest());
        ask(alice, id, " ").andExpect(status().isBadRequest());
        ask(alice, id, "x".repeat(2001)).andExpect(status().isBadRequest());
        mvc.perform(post(URL + "/" + id + "/messages").header("Authorization", bearer(alice))
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("question", "Examens ?", "categoryCodes", java.util.List.of("NOT VALID")))))
                .andExpect(status().isBadRequest());
        mvc.perform(get(URL + "/not-a-uuid").header("Authorization", bearer(alice))).andExpect(status().isBadRequest());
        mvc.perform(get(URL).param("size", "500").header("Authorization", bearer(alice)))
                .andExpect(status().isBadRequest());
        assertThat(AI.received()).isEmpty();
    }
}
