package com.pfaPrjt.services.reporting.config;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;

/**
 * {@code reporting.*}. {@code timeZone}: the calendar used to count "per day" (from .env,
 * REPORTING_TIME_ZONE; no default, so a wrong deployment fails at start).
 */
@Validated
@ConfigurationProperties(prefix = "reporting")
public record ReportingProperties(@NotNull ZoneId timeZone) {
}
