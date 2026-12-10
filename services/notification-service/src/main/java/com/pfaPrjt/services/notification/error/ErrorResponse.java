package com.pfaPrjt.services.notification.error;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Uniform error body, identical in shape to the API Gateway's
 * {@code { timestamp, status, error, message, path, requestId }}, plus field errors for
 * validation failures.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorResponse(
        String timestamp,
        int status,
        String error,
        String message,
        String path,
        String requestId,
        List<FieldViolation> fieldErrors) {

    public record FieldViolation(String field, String message) {
    }
}
