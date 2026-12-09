package com.pfaPrjt.services.assistant.client;

import java.net.ConnectException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.pfaPrjt.services.assistant.client.AiServiceException.Reason;
import com.pfaPrjt.services.assistant.config.AssistantProperties;
import com.pfaPrjt.services.assistant.web.RequestIdMdcFilter;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Internal REST client of the AI Service (README §7.2 step 3). Forwards the <b>user's own token</b>:
 * the AI Service verifies it and derives the access scope from its claims, never from this body.
 *
 * <p>The whole call is bounded by {@code assistant.ai.timeout}: a slow model gives the user a clear
 * 504 instead of a blocked request. No retry here: a question is expensive, and the user can ask
 * again.
 */
@Component
public class AiServiceClient {

    private static final Logger log = LoggerFactory.getLogger(AiServiceClient.class);
    private static final String ANSWERS_PATH = "/internal/v1/answers";
    private static final Duration MAX_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private final RestClient restClient;
    private final JsonMapper jsonMapper;
    private final MeterRegistry meters;

    public AiServiceClient(AssistantProperties properties, JsonMapper jsonMapper, MeterRegistry meters) {
        Duration timeout = properties.ai().timeout();
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout.compareTo(MAX_CONNECT_TIMEOUT) < 0 ? timeout : MAX_CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .baseUrl(properties.ai().baseUrl().toString())
                .requestFactory(requestFactory)
                .build();
        this.jsonMapper = jsonMapper;
        this.meters = meters;
    }

    public AiAnswer answer(String bearerToken, AiAnswerRequest request) {
        Timer.Sample sample = Timer.start(meters);
        String outcome = "error";
        try {
            String body = restClient.post()
                    .uri(ANSWERS_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .headers(headers -> {
                        String requestId = MDC.get(RequestIdMdcFilter.MDC_KEY);
                        if (requestId != null) {
                            headers.set(RequestIdMdcFilter.HEADER, requestId);
                        }
                    })
                    .body(jsonMapper.writeValueAsString(request))
                    .retrieve()
                    .body(String.class);
            AiAnswer answer = parse(body);
            outcome = answer.status().toLowerCase();
            return answer;
        } catch (RestClientResponseException e) {
            outcome = "http_" + e.getStatusCode().value();
            throw fromStatus(e);
        } catch (ResourceAccessException e) {
            boolean timedOut = causedBy(e, HttpTimeoutException.class);
            outcome = timedOut ? "timeout" : "unreachable";
            log.warn("AI Service {}: {}", timedOut ? "timed out" : "unreachable", e.getMessage());
            throw new AiServiceException(timedOut ? Reason.TIMEOUT : Reason.UNAVAILABLE,
                    timedOut ? "The AI Service did not answer in time." : "The AI Service is unreachable.", e);
        } catch (RestClientException e) {
            log.warn("AI Service call failed: {}", e.getMessage());
            throw new AiServiceException(Reason.FAILED, "The AI Service call failed.", e);
        } finally {
            sample.stop(Timer.builder("assistant.ai.calls")
                    .description("Calls to the AI Service answers endpoint")
                    .tag("outcome", outcome)
                    .register(meters));
        }
    }

    private AiAnswer parse(String body) {
        try {
            AiAnswer answer = jsonMapper.readValue(body, AiAnswer.class);
            if (answer == null || answer.answer() == null
                    || !("ANSWERED".equals(answer.status()) || "NO_CONTEXT".equals(answer.status()))) {
                throw new AiServiceException(Reason.FAILED, "Unexpected AI Service response.", null);
            }
            return answer;
        } catch (JacksonException e) {
            throw new AiServiceException(Reason.FAILED, "Malformed AI Service response.", e);
        }
    }

    private static AiServiceException fromStatus(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        if (status == 504) {
            return new AiServiceException(Reason.TIMEOUT, "The language model did not answer in time.", e);
        }
        if (status == 503 || status == 502) {
            return new AiServiceException(Reason.UNAVAILABLE, "The AI runtime is unavailable.", e);
        }
        if (status == 403) {
            return new AiServiceException(Reason.FORBIDDEN, "No permission to read documents.", e);
        }
        log.error("AI Service answered {}: {}", status, e.getResponseBodyAsString());
        return new AiServiceException(Reason.FAILED, "The AI Service rejected the request.", e);
    }

    private static boolean causedBy(Throwable error, Class<? extends Throwable> type) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
            if (t instanceof ConnectException) {
                return false;
            }
        }
        return false;
    }
}
