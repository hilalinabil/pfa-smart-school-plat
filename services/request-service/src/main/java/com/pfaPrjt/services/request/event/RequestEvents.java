package com.pfaPrjt.services.request.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Payloads published on {@code request.events} (contracts/events/request.events.md), key =
 * requestId. Every event repeats the fields consumers need to route it (requester, assignee,
 * department, reference, type), so no consumer has to call this service. Comment texts and file
 * contents are never published.
 */
public final class RequestEvents {

    public static final String REQUEST_SUBMITTED = "RequestSubmitted";
    public static final String REQUEST_ASSIGNED = "RequestAssigned";
    public static final String REQUEST_STATUS_CHANGED = "RequestStatusChanged";
    public static final String REQUEST_COMMENT_ADDED = "RequestCommentAdded";
    public static final String REQUEST_ATTACHMENT_ADDED = "RequestAttachmentAdded";

    private RequestEvents() {
    }

    public record RequestSubmitted(UUID requestId, String reference, String typeCode, String typeLabel,
            String subject, UUID requesterId, String departmentCode, String status, UUID submittedBy,
            Instant submittedAt) {
    }

    public record RequestAssigned(UUID requestId, String reference, String typeCode, String typeLabel,
            UUID requesterId, String departmentCode, String status, UUID assigneeId, UUID previousAssigneeId,
            UUID assignedBy) {
    }

    public record RequestStatusChanged(UUID requestId, String reference, String typeCode, String typeLabel,
            UUID requesterId, String departmentCode, UUID assigneeId, String fromStatus, String toStatus,
            String reason, UUID changedBy, Instant changedAt) {
    }

    public record RequestCommentAdded(UUID requestId, String reference, String typeCode, String typeLabel,
            UUID requesterId, String departmentCode, UUID assigneeId, String status, UUID commentId,
            boolean internal, UUID addedBy) {
    }

    public record RequestAttachmentAdded(UUID requestId, String reference, String typeCode, String typeLabel,
            UUID requesterId, String departmentCode, UUID assigneeId, String status, UUID attachmentId,
            String filename, String contentType, long sizeBytes, UUID addedBy) {
    }
}
