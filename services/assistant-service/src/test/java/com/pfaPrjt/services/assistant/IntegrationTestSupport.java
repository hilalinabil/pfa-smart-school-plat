package com.pfaPrjt.services.assistant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Full application with real PostgreSQL and Kafka and a stub AI Service; data is wiped before each test. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestTokens.class})
public abstract class IntegrationTestSupport {

    /** Shared by every test class (the Spring context is cached, so is its AI Service URL). */
    protected static final AiServiceStub AI = new AiServiceStub();

    @DynamicPropertySource
    static void aiService(DynamicPropertyRegistry registry) {
        registry.add("assistant.ai.base-url", AI::url);
    }

    /** Permissions of the seeded Student role (identity-service V2). */
    protected static final String[] STUDENT_PERMISSIONS = {"document:read:public", "assistant:use"};
    protected static final String URL = "/api/v1/assistant/conversations";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper json;

    protected final UUID aliceId = UUID.randomUUID();
    protected final UUID bobId = UUID.randomUUID();
    protected String alice;
    protected String bob;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("truncate conversation, chat_message, message_citation, outbox_event");
        AI.reset();
        alice = TestTokens.token(aliceId, STUDENT_PERMISSIONS);
        bob = TestTokens.token(bobId, STUDENT_PERMISSIONS);
    }

    protected JsonNode createConversation(String token, String title) throws Exception {
        String body = title == null ? "{}" : toJson(Map.of("title", title));
        String response = mvc.perform(post(URL).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    protected UUID conversationId(String token) throws Exception {
        return UUID.fromString(createConversation(token, null).get("id").asString());
    }

    protected ResultActions ask(String token, UUID conversationId, String question) throws Exception {
        return mvc.perform(post(URL + "/" + conversationId + "/messages").header("Authorization", bearer(token))
                .header("X-Request-Id", "req-" + UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("question", question))));
    }

    /** An AI Service answer citing one chunk of {@code documentId} as [1]. */
    protected static String answered(String text, UUID documentId) {
        return """
                {"status":"ANSWERED","answer":"%s","model":"llama3.2","embeddingModel":"embeddinggemma",
                 "citations":[{"index":1,"chunkId":"%s","documentId":"%s","versionNumber":2,
                   "title":"Règlement des examens","filename":"reglement.pdf","pageNumber":3,
                   "excerpt":"La session de rattrapage a lieu du 5 au 16 juillet 2027…","score":0.56}]}
                """.formatted(text, UUID.randomUUID(), documentId);
    }

    protected static final String NO_CONTEXT = """
            {"status":"NO_CONTEXT","answer":"Je ne trouve pas cette information.","citations":[],
             "model":"llama3.2","embeddingModel":"embeddinggemma"}
            """;

    protected String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }
}
