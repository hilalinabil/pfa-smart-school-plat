package com.pfaPrjt.services.notification.config;

import java.time.Duration;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Settings under {@code notifications.*} (config-repo/notification-service.yml). */
@Validated
@ConfigurationProperties("notifications")
public record NotificationProperties(
        @Valid @NotNull Mail mail,
        @Valid @DefaultValue Retention retention,
        @Valid @DefaultValue Kafka kafka) {

    /**
     * @param from     sender, e.g. {@code Université <no-reply@univ.ma>} ({@code MAIL_FROM})
     * @param timeZone time zone of the dates written in emails ({@code MAIL_TIME_ZONE})
     */
    public record Mail(@NotBlank String from, @NotNull ZoneId timeZone) {
    }

    /** @param days notifications older than this are deleted */
    public record Retention(@DefaultValue("180") @Min(1) int days) {
    }

    /**
     * Consumer retries before a message goes to its dead-letter topic: {@code maxAttempts}
     * deliveries, waiting {@code retryInitialInterval}, then twice as long each time (an SMTP
     * outage of about a minute is absorbed with the defaults).
     */
    public record Kafka(
            @DefaultValue("6") @Min(1) int maxAttempts,
            @DefaultValue("2s") @NotNull Duration retryInitialInterval) {
    }
}
