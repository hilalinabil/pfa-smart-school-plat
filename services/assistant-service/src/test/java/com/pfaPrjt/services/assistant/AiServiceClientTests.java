package com.pfaPrjt.services.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.pfaPrjt.services.assistant.client.AiAnswerRequest;
import com.pfaPrjt.services.assistant.client.AiServiceClient;
import com.pfaPrjt.services.assistant.client.AiServiceException;
import com.pfaPrjt.services.assistant.config.AssistantProperties;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/** The AI Service client on its own (no Spring context). */
class AiServiceClientTests {

    private static AiServiceClient client(String url, SimpleMeterRegistry meters) {
        return new AiServiceClient(new AssistantProperties(
                new AssistantProperties.Ai(URI.create(url), Duration.ofSeconds(2)),
                new AssistantProperties.Conversation(10, 200), new AssistantProperties.Retention(180)),
                JsonMapper.builder().build(), meters);
    }

    private static final AiAnswerRequest REQUEST = new AiAnswerRequest("Question ?", List.of(), List.of());

    @Test
    void unreachableServiceIsUnavailable() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        SimpleMeterRegistry meters = new SimpleMeterRegistry();

        assertThatThrownBy(() -> client("http://127.0.0.1:" + closedPort, meters).answer("token", REQUEST))
                .isInstanceOfSatisfying(AiServiceException.class,
                        e -> assertThat(e.getReason()).isEqualTo(AiServiceException.Reason.UNAVAILABLE));
        assertThat(meters.get("assistant.ai.calls").tag("outcome", "unreachable").timer().count()).isEqualTo(1);
    }

    @Test
    void answerIsParsedAndUnknownFieldsIgnored() {
        AiServiceStub stub = new AiServiceStub();
        stub.reply(200, """
                {"status":"ANSWERED","answer":"Oui [1].","model":"m","embeddingModel":"e","addedLater":true,
                 "citations":[{"index":1,"chunkId":"7d0c3e7e-56a5-4f31-9e3e-6f1b0e0b8f00",
                   "documentId":"7d0c3e7e-56a5-4f31-9e3e-6f1b0e0b8f01","versionNumber":1,"title":"T",
                   "filename":"f.pdf","pageNumber":null,"excerpt":"x","score":0.5,"extra":1}]}
                """);
        SimpleMeterRegistry meters = new SimpleMeterRegistry();

        var answer = client(stub.url(), meters).answer("token", REQUEST);

        assertThat(answer.status()).isEqualTo("ANSWERED");
        assertThat(answer.citationsOrEmpty()).singleElement()
                .satisfies(c -> assertThat(c.pageNumber()).isNull());
        assertThat(meters.get("assistant.ai.calls").tag("outcome", "answered").timer().count()).isEqualTo(1);
    }
}
