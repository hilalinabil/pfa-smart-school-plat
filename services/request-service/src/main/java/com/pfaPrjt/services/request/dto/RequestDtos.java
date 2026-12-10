package com.pfaPrjt.services.request.dto;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.pfaPrjt.services.request.entity.RequestStatus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response bodies of /api/v1/requests (contracts/openapi/request-service.yaml). */
public final class RequestDtos {

    public static final String CODE_PATTERN = "^[a-z0-9][a-z0-9-]{0,49}$";

    private RequestDtos() {
    }

    // ------------------------------------------------------------------ types
    public record RequestTypeView(String code, String label, String description, String handlingDepartment,
            boolean requiresAttachment, boolean active, int sortOrder) {
    }

    public record RequestTypeForm(
            @NotBlank @Size(max = 150) String label,
            @Size(max = 2000) String description,
            @Pattern(regexp = CODE_PATTERN) String handlingDepartment,
            boolean requiresAttachment,
            @NotNull Boolean active,
            @Min(0) @Max(10_000) int sortOrder) {
    }

    public record NewRequestType(@NotBlank @Pattern(regexp = CODE_PATTERN) String code,
            @NotNull @jakarta.validation.Valid RequestTypeForm details) {
    }

    // ------------------------------------------------------------------ requests
    /** Multipart fields of POST /api/v1/requests (files come as repeated "files" parts). */
    public record NewRequestForm(
            @NotBlank @Pattern(regexp = CODE_PATTERN) String typeCode,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 5000) String description) {
    }

    /** {@code name} is null when the person is not (yet) in the local directory. */
    public record PersonRef(UUID id, String name) {
    }

    public record TypeRef(String code, String label) {
    }

    public record RequestSummary(UUID id, String reference, TypeRef type, String subject, RequestStatus status,
            PersonRef requester, PersonRef assignee, String departmentCode, Instant createdAt, Instant updatedAt,
            Instant closedAt) {
    }

    public record HistoryEntry(RequestStatus fromStatus, RequestStatus toStatus, PersonRef changedBy, String reason,
            Instant changedAt) {
    }

    public record CommentView(UUID id, PersonRef author, String body, boolean internal, Instant createdAt) {
    }

    public record AttachmentView(UUID id, String filename, String contentType, long sizeBytes, String sha256,
            PersonRef uploadedBy, Instant uploadedAt) {
    }

    /** What the caller may do now, so a client shows only the right buttons. */
    public record Actions(Set<RequestStatus> transitions, boolean comment, boolean commentInternal, boolean assign,
            boolean addAttachment) {
    }

    public record RequestDetail(RequestSummary summary, String description, List<HistoryEntry> history,
            List<CommentView> comments, List<AttachmentView> attachments, Actions actions) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    // ------------------------------------------------------------------ actions
    public record TransitionForm(@NotNull RequestStatus status, @Size(max = 2000) String reason) {
    }

    /** {@code assigneeId} null = unassign. */
    public record AssignForm(UUID assigneeId) {
    }

    public record CommentForm(@NotBlank @Size(max = 5000) String body, boolean internal) {
    }

    public record StaffMember(UUID id, String name, String email, String userType, String departmentCode) {
    }

    /** List filters; all optional. */
    public enum View { ALL, MINE, ASSIGNED_TO_ME }

    public record RequestFilter(View view, RequestStatus status, String typeCode, String departmentCode,
            Boolean unassigned) {
    }

    /** A file to send back: name, type, size and how to open it. */
    public record FileDownload(String filename, String contentType, long sizeBytes, java.io.InputStream content) {
    }
}
