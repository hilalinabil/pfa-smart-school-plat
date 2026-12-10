package com.pfaPrjt.services.notification.error;

import java.time.Instant;
import java.util.List;

import org.slf4j.MDC;
import org.springframework.http.HttpStatus;

import com.pfaPrjt.services.notification.web.RequestIdMdcFilter;

import jakarta.servlet.http.HttpServletRequest;

final class ErrorResponses {

    private ErrorResponses() {
    }

    static ErrorResponse of(HttpStatus status, String message, HttpServletRequest request) {
        return of(status, message, request, List.of());
    }

    static ErrorResponse of(HttpStatus status, String message, HttpServletRequest request,
            List<ErrorResponse.FieldViolation> fieldErrors) {
        String requestId = MDC.get(RequestIdMdcFilter.MDC_KEY);
        if (requestId == null) {
            requestId = request.getHeader(RequestIdMdcFilter.HEADER);
        }
        return new ErrorResponse(
                Instant.now().toString(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI(),
                requestId,
                fieldErrors);
    }
}
