package com.pfaPrjt.services.assistant.config;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Settings under {@code assistant.*} (config-repo/assistant-service.yml). */
@Validated
@ConfigurationProperties("assistant")
public record AssistantProperties(
        @Valid @NotNull Ai ai,
        @Valid @DefaultValue Conversation conversation,
        @Valid @DefaultValue Retention retention) {

    /**
     * @param baseUrl AI Service URL ({@code AI_SERVICE_URL}); internal Docker network only
     * @param timeout whole call (connect + answer) ({@code AI_SERVICE_TIMEOUT})
     */
    public record Ai(@NotNull URI baseUrl, @NotNull Duration timeout) {
    }

    /**
     * @param historyMessages earlier messages sent with a question (context for follow-ups)
     * @param maxMessages     messages per conversation (each exchange adds two)
     */
    public record Conversation(
            @DefaultValue("10") @Min(0) @Max(20) int historyMessages,
            @DefaultValue("200") @Min(2) int maxMessages) {
    }

    /** @param days conversations without activity for longer are deleted ({@code ASSISTANT_RETENTION_DAYS}) */
    public record Retention(@DefaultValue("180") @Min(1) int days) {
    }
}
