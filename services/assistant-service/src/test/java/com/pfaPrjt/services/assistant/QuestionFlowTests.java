package com.pfaPrjt.services.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.ConsumerFactory;

import tools.jackson.databind.JsonNode;

/** Asking questions (README §7.2): AI Service call, storage, event, failure handling. */
class QuestionFlowTests extends IntegrationTestSupport {

    private static final String QUESTION = "Quand a lieu la session de rattrapage ?";

    @Autowired
    private ConsumerFactory<String, String> consumers;

    @Test
    void answerIsStoredWithCitationsAndReturned() throws Exception {
        UUID id = conversationId(alice);
        UUID documentId = UUID.randomUUID();
        AI.reply(200, answered("Du 5 au 16 juillet 2027 [1].", documentId));

        ask(alice, id, "  " + QUESTION + "  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conversationId").value(id.toString()))
                .andExpect(jsonPath("$.conversationTitle").value(QUESTION))
                .andExpect(jsonPath("$.question.role").value("USER"))
                .andExpect(jsonPath("$.question.content").value(QUESTION))
                .andExpect(jsonPath("$.question.seq").value(1))
                .andExpect(jsonPath("$.question.citations").doesNotExist())
                .andExpect(jsonPath("$.answer.role").value("ASSISTANT"))
                .andExpect(jsonPath("$.answer.seq").value(2))
                .andExpect(jsonPath("$.answer.content").value("Du 5 au 16 juillet 2027 [1]."))
                .andExpect(jsonPath("$.answer.answerStatus").value("ANSWERED"))
                .andExpect(jsonPath("$.answer.model").value("llama3.2"))
                .andExpect(jsonPath("$.answer.latencyMs").isNumber())
                .andExpect(jsonPath("$.answer.citations[0].index").value(1))
                .andExpect(jsonPath("$.answer.citations[0].documentId").value(documentId.toString()))
                .andExpect(jsonPath("$.answer.citations[0].title").value("Règlement des examens"))
                .andExpect(jsonPath("$.answer.citations[0].pageNumber").value(3));

        // The AI Service got the user's own token, the request ID and the question.
        AiServiceStub.Received call = AI.received().getFirst();
        assertThat(call.authorization()).isEqualTo("Bearer " + alice);
        assertThat(call.requestId()).startsWith("req-");
        JsonNode sent = json.readTree(call.body());
        assertThat(sent.get("question").asString()).isEqualTo(QUESTION);
        assertThat(sent.has("history")).as("no history for the first question").isFalse();

        // Stored: reading the conversation gives the same exchange.
        mvc.perform(get(URL + "/" + id).header("Authorization", bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messageCount").value(2))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[1].citations[0].filename").value("reglement.pdf"))
                .andExpect(jsonPath("$.messages[1].citations[0].excerpt")
                        .value("La session de rattrapage a lieu du 5 au 16 juillet 2027…"));
    }

    @Test
    void followUpSendsHistoryOldestFirst() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(200, answered("Du 5 au 16 juillet 2027 [1].", UUID.randomUUID()));
        ask(alice, id, QUESTION).andExpect(status().isCreated());
        AI.reply(200, answered("Oui, à 10/20 [1].", UUID.randomUUID()));

        ask(alice, id, "Et la note est-elle plafonnée ?").andExpect(status().isCreated())
                .andExpect(jsonPath("$.question.seq").value(3))
                .andExpect(jsonPath("$.conversationTitle").value(QUESTION));

        JsonNode history = json.readTree(AI.received().get(1).body()).get("history");
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.get(0).get("role").asString()).isEqualTo("user");
        assertThat(history.get(0).get("content").asString()).isEqualTo(QUESTION);
        assertThat(history.get(1).get("role").asString()).isEqualTo("assistant");
        assertThat(history.get(1).get("content").asString()).isEqualTo("Du 5 au 16 juillet 2027 [1].");
    }

    @Test
    void categoryFilterIsForwarded() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(200, NO_CONTEXT);

        mvc.perform(post(URL + "/" + id + "/messages").header("Authorization", bearer(alice))
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("question", QUESTION, "categoryCodes", List.of("examens")))))
                .andExpect(status().isCreated());

        JsonNode sent = json.readTree(AI.received().getFirst().body());
        assertThat(sent.get("categoryCodes").get(0).asString()).isEqualTo("examens");
    }

    @Test
    void noContextAnswerIsStoredWithoutCitations() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(200, NO_CONTEXT);

        ask(alice, id, "Quelle est la recette de la pizza ?").andExpect(status().isCreated())
                .andExpect(jsonPath("$.answer.answerStatus").value("NO_CONTEXT"))
                .andExpect(jsonPath("$.answer.citations.length()").value(0));
        assertThat(jdbc.queryForObject("select count(*) from message_citation", Integer.class)).isZero();
    }

    @Test
    void answeredEventIsPublishedWithoutConversationText() throws Exception {
        UUID id = conversationId(alice);
        UUID documentId = UUID.randomUUID();
        AI.reply(200, answered("Du 5 au 16 juillet 2027 [1].", documentId));
        ask(alice, id, QUESTION).andExpect(status().isCreated());

        Properties fromStart = new Properties();
        fromStart.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (Consumer<String, String> consumer = consumers.createConsumer("test-" + UUID.randomUUID(), null, null,
                fromStart)) {
            consumer.subscribe(List.of("assistant.events"));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                    if (id.toString().equals(r.key())) {
                        found.add(r);
                    }
                });
                return !found.isEmpty();
            });
        }

        JsonNode envelope = json.readTree(found.getFirst().value());
        assertThat(envelope.get("eventType").asString()).isEqualTo("AssistantQuestionAnswered");
        assertThat(envelope.get("producer").asString()).isEqualTo("assistant-service");
        assertThat(envelope.get("eventVersion").asInt()).isEqualTo(1);
        assertThat(envelope.get("correlationId").asString()).startsWith("req-");
        JsonNode payload = envelope.get("payload");
        assertThat(payload.get("conversationId").asString()).isEqualTo(id.toString());
        assertThat(payload.get("userId").asString()).isEqualTo(aliceId.toString());
        assertThat(payload.get("answerStatus").asString()).isEqualTo("ANSWERED");
        assertThat(payload.get("model").asString()).isEqualTo("llama3.2");
        assertThat(payload.get("citationCount").asInt()).isEqualTo(1);
        assertThat(payload.get("citedDocumentIds").get(0).asString()).isEqualTo(documentId.toString());
        assertThat(found.getFirst().value()).as("no question or answer text in events")
                .doesNotContain("rattrapage").doesNotContain("juillet");
    }

    @Test
    void aiUnavailableGives503AndStoresNothing() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(503, "{\"status\":503,\"message\":\"The language model is unavailable.\"}");

        ask(alice, id, QUESTION).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(
                        "The assistant is temporarily unavailable. Please try again in a moment."))
                .andExpect(jsonPath("$.requestId").exists());
        assertNothingStored(id);
    }

    @Test
    void slowAiGives504AfterTheTimeout() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(200, NO_CONTEXT, Duration.ofSeconds(4));   // test timeout: 2s

        long started = System.nanoTime();
        ask(alice, id, QUESTION).andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.message").value("The assistant took too long to answer. Please try again."));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(3500));
        assertNothingStored(id);
    }

    @Test
    void aiTimeoutStatusGives504() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(504, "{\"status\":504}");
        ask(alice, id, QUESTION).andExpect(status().isGatewayTimeout());
        assertNothingStored(id);
    }

    @Test
    void aiForbiddenGives403() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(403, "{\"status\":403}");
        ask(alice, id, QUESTION).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to read university documents."));
        assertNothingStored(id);
    }

    @Test
    void malformedAiResponseGives502() throws Exception {
        UUID id = conversationId(alice);
        AI.reply(200, "{\"status\":\"MAYBE\",\"answer\":\"?\"}");
        ask(alice, id, QUESTION).andExpect(status().isBadGateway());
        AI.reply(200, "not json");
        ask(alice, id, QUESTION).andExpect(status().isBadGateway());
        AI.reply(500, "{}");
        ask(alice, id, QUESTION).andExpect(status().isBadGateway());
        assertNothingStored(id);
    }

    @Test
    void fullConversationIsRejectedBeforeCallingTheAi() throws Exception {
        UUID id = conversationId(alice);
        jdbc.update("update conversation set message_count = 199 where id = ?", id);

        ask(alice, id, QUESTION).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This conversation is full. Start a new conversation."));
        assertThat(AI.received()).isEmpty();
    }

    private void assertNothingStored(UUID id) {
        assertThat(jdbc.queryForObject("select count(*) from chat_message where conversation_id = ?", Integer.class,
                id)).isZero();
        assertThat(jdbc.queryForObject("select message_count from conversation where id = ?", Integer.class, id))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from outbox_event", Integer.class)).isZero();
    }
}
