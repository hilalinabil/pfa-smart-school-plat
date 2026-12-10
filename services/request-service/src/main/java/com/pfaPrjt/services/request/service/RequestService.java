package com.pfaPrjt.services.request.service;

import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.pfaPrjt.services.request.config.RequestProperties;
import com.pfaPrjt.services.request.dto.RequestDtos.Actions;
import com.pfaPrjt.services.request.dto.RequestDtos.AttachmentView;
import com.pfaPrjt.services.request.dto.RequestDtos.CommentView;
import com.pfaPrjt.services.request.dto.RequestDtos.FileDownload;
import com.pfaPrjt.services.request.dto.RequestDtos.HistoryEntry;
import com.pfaPrjt.services.request.dto.RequestDtos.NewRequestForm;
import com.pfaPrjt.services.request.dto.RequestDtos.PageResponse;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestDetail;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestFilter;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestSummary;
import com.pfaPrjt.services.request.dto.RequestDtos.StaffMember;
import com.pfaPrjt.services.request.dto.RequestDtos.TypeRef;
import com.pfaPrjt.services.request.entity.AdminRequest;
import com.pfaPrjt.services.request.entity.DirectoryUser;
import com.pfaPrjt.services.request.entity.RequestAttachment;
import com.pfaPrjt.services.request.entity.RequestComment;
import com.pfaPrjt.services.request.entity.RequestStatus;
import com.pfaPrjt.services.request.entity.RequestType;
import com.pfaPrjt.services.request.entity.StatusChange;
import com.pfaPrjt.services.request.error.ApiException;
import com.pfaPrjt.services.request.event.OutboxWriter;
import com.pfaPrjt.services.request.event.RequestEvents;
import com.pfaPrjt.services.request.event.Topics;
import com.pfaPrjt.services.request.repository.AdminRequestRepository;
import com.pfaPrjt.services.request.repository.DirectoryUserRepository;
import com.pfaPrjt.services.request.repository.RequestAttachmentRepository;
import com.pfaPrjt.services.request.repository.RequestCommentRepository;
import com.pfaPrjt.services.request.repository.RequestTypeRepository;
import com.pfaPrjt.services.request.repository.StatusChangeRepository;
import com.pfaPrjt.services.request.storage.StoredFiles;
import com.pfaPrjt.services.request.storage.StoredFiles.StoredFile;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Administrative requests (README §4.4, §7.3). Every change and its event are written in one
 * transaction (outbox). A request the caller may not read is reported as not found (404), so
 * its existence is not revealed; a forbidden action on a readable request is 403; an action the
 * current status does not allow is 409.
 */
@Service
public class RequestService {

    private static final Logger log = LoggerFactory.getLogger(RequestService.class);
    static final String NOT_FOUND = "Request not found.";

    private final AdminRequestRepository requests;
    private final RequestTypeRepository types;
    private final StatusChangeRepository history;
    private final RequestCommentRepository comments;
    private final RequestAttachmentRepository attachments;
    private final DirectoryUserRepository users;
    private final Directory directory;
    private final StoredFiles files;
    private final RequestProperties properties;
    private final OutboxWriter outbox;
    private final MeterRegistry meters;
    private final Clock clock;

    public RequestService(AdminRequestRepository requests, RequestTypeRepository types, StatusChangeRepository history,
            RequestCommentRepository comments, RequestAttachmentRepository attachments, DirectoryUserRepository users,
            Directory directory, StoredFiles files, RequestProperties properties, OutboxWriter outbox,
            MeterRegistry meters, Clock clock) {
        this.requests = requests;
        this.types = types;
        this.history = history;
        this.comments = comments;
        this.attachments = attachments;
        this.users = users;
        this.directory = directory;
        this.files = files;
        this.properties = properties;
        this.outbox = outbox;
        this.meters = meters;
        this.clock = clock;
    }

    // ------------------------------------------------------------------------ submit
    @Transactional
    public RequestDetail submit(RequestAccess access, NewRequestForm form, List<MultipartFile> uploads) {
        RequestType type = types.findById(form.typeCode()).filter(RequestType::isActive)
                .orElseThrow(() -> ApiException.badRequest("Unknown or inactive request type."));
        List<MultipartFile> given = uploads == null ? List.of() : uploads.stream().filter(f -> !f.isEmpty()).toList();
        if (type.isRequiresAttachment() && given.isEmpty()) {
            throw ApiException.badRequest("This request type needs at least one attachment.");
        }
        if (given.size() > properties.attachments().maxPerRequest()) {
            throw ApiException.badRequest("At most " + properties.attachments().maxPerRequest() + " files per request.");
        }
        Instant now = clock.instant();
        String department = type.getHandlingDepartment() != null ? type.getHandlingDepartment()
                : users.findById(access.userId()).map(DirectoryUser::getDepartmentCode).orElse(null);
        AdminRequest request = requests.save(new AdminRequest(nextReference(now), type, access.userId(), department,
                form.subject().strip(), form.description().strip(), now));
        history.save(new StatusChange(request.getId(), null, RequestStatus.SUBMITTED, access.userId(), null, now));
        outbox.append(Topics.REQUEST_EVENTS, request.getId(), RequestEvents.REQUEST_SUBMITTED,
                new RequestEvents.RequestSubmitted(request.getId(), request.getReference(), type.getCode(),
                        type.getLabel(), request.getSubject(), access.userId(), department,
                        RequestStatus.SUBMITTED.name(), access.userId(), now));
        for (MultipartFile upload : given) {
            storeAttachment(request, upload, access.userId(), now);
        }
        meters.counter("requests.submitted", "type", type.getCode()).increment();
        log.info("Request {} ({}) submitted, department {}", request.getReference(), type.getCode(), department);
        return detail(request, access);
    }

    private String nextReference(Instant now) {
        return "DEM-%d-%06d".formatted(Year.from(now.atZone(ZoneOffset.UTC)).getValue(), requests.nextReferenceNumber());
    }

    // ------------------------------------------------------------------------ read
    @Transactional(readOnly = true)
    public PageResponse<RequestSummary> list(RequestAccess access, RequestFilter filter, int page, int size) {
        Specification<AdminRequest> spec = access.readable().and(filters(access, filter));
        Page<AdminRequest> result = requests.findAll(spec,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"))));
        Directory.Names names = directory.names(result.getContent().stream()
                .flatMap(r -> Stream.of(r.getRequesterId(), r.getAssigneeId())).toList());
        return new PageResponse<>(result.map(r -> summary(r, names)).getContent(), result.getNumber(),
                result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private static Specification<AdminRequest> filters(RequestAccess access, RequestFilter f) {
        return (root, query, cb) -> {
            var where = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (f.view() == com.pfaPrjt.services.request.dto.RequestDtos.View.MINE) {
                where.add(cb.equal(root.get("requesterId"), access.userId()));
            } else if (f.view() == com.pfaPrjt.services.request.dto.RequestDtos.View.ASSIGNED_TO_ME) {
                where.add(cb.equal(root.get("assigneeId"), access.userId()));
            }
            if (f.status() != null) {
                where.add(cb.equal(root.get("status"), f.status()));
            }
            if (f.typeCode() != null) {
                where.add(cb.equal(root.get("type").get("code"), f.typeCode()));
            }
            if (f.departmentCode() != null) {
                where.add(cb.equal(root.get("departmentCode"), f.departmentCode()));
            }
            if (Boolean.TRUE.equals(f.unassigned())) {
                where.add(cb.isNull(root.get("assigneeId")));
            }
            return cb.and(where.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    @Transactional(readOnly = true)
    public RequestDetail get(RequestAccess access, UUID id) {
        return detail(readable(access, id), access);
    }

    // ------------------------------------------------------------------------ status
    @Transactional
    public RequestDetail transition(RequestAccess access, UUID id, RequestStatus target, String reason) {
        AdminRequest request = readable(access, id);
        changeStatus(request, access, target, reason == null || reason.isBlank() ? null : reason.strip());
        return detail(request, access);
    }

    private void changeStatus(AdminRequest request, RequestAccess access, RequestStatus target, String reason) {
        RequestStatus from = request.getStatus();
        Set<RequestStatus> allowed = StatusWorkflow.allowed(request, access);
        if (!allowed.contains(target)) {
            if (!access.canProcess(request) && !access.isRequester(request)) {
                throw ApiException.forbidden("You may not change the status of this request.");
            }
            throw ApiException.conflict("A request in status " + from + " cannot move to " + target
                    + (allowed.isEmpty() ? "." : ". Allowed: " + allowed + "."));
        }
        if (StatusWorkflow.needsReason(target) && reason == null) {
            throw ApiException.badRequest("A reason is required to move a request to " + target + ".");
        }
        Instant now = clock.instant();
        // Taking a request into review makes the reviewer its assignee if nobody is.
        if (target == RequestStatus.UNDER_REVIEW && from == RequestStatus.SUBMITTED && request.getAssigneeId() == null) {
            assign(request, access.userId(), access.userId(), now);
        }
        request.moveTo(target, now);
        history.save(new StatusChange(request.getId(), from, target, access.userId(), reason, now));
        outbox.append(Topics.REQUEST_EVENTS, request.getId(), RequestEvents.REQUEST_STATUS_CHANGED,
                new RequestEvents.RequestStatusChanged(request.getId(), request.getReference(),
                        request.getType().getCode(), request.getType().getLabel(), request.getRequesterId(),
                        request.getDepartmentCode(), request.getAssigneeId(), from.name(), target.name(), reason,
                        access.userId(), now));
        meters.counter("requests.status_changes", "to", target.name()).increment();
        log.info("Request {}: {} -> {}", request.getReference(), from, target);
    }

    // ------------------------------------------------------------------------ assignment
    @Transactional
    public RequestDetail assign(RequestAccess access, UUID id, UUID assigneeId) {
        AdminRequest request = readable(access, id);
        if (!access.canAssign(request)) {
            throw ApiException.forbidden("You may not assign this request.");
        }
        if (request.getStatus().isFinal()) {
            throw ApiException.conflict("A request in status " + request.getStatus() + " cannot be reassigned.");
        }
        if (assigneeId != null) {
            DirectoryUser assignee = users.findById(assigneeId).filter(DirectoryUser::isKnown)
                    .orElseThrow(() -> ApiException.badRequest("Unknown user."));
            if ("STUDENT".equals(assignee.getUserType()) || !"ACTIVE".equals(assignee.getAccountStatus())) {
                throw ApiException.badRequest("A request can only be assigned to an active staff member or teacher.");
            }
        }
        if (java.util.Objects.equals(assigneeId, request.getAssigneeId())) {
            return detail(request, access);
        }
        assign(request, assigneeId, access.userId(), clock.instant());
        return detail(request, access);
    }

    private void assign(AdminRequest request, UUID assigneeId, UUID by, Instant now) {
        UUID previous = request.getAssigneeId();
        request.assignTo(assigneeId, now);
        outbox.append(Topics.REQUEST_EVENTS, request.getId(), RequestEvents.REQUEST_ASSIGNED,
                new RequestEvents.RequestAssigned(request.getId(), request.getReference(),
                        request.getType().getCode(), request.getType().getLabel(), request.getRequesterId(),
                        request.getDepartmentCode(), request.getStatus().name(), assigneeId, previous, by));
    }

    @Transactional(readOnly = true)
    public List<StaffMember> assignableStaff(RequestAccess access, String departmentCode) {
        if (!access.has(RequestAccess.ASSIGN)) {
            throw ApiException.forbidden("You may not assign requests.");
        }
        boolean all = access.has(RequestAccess.READ_ALL) && departmentCode == null;
        Set<String> departments = departmentCode != null ? Set.of(departmentCode) : access.departments();
        if (!all && departments.isEmpty()) {
            return List.of();
        }
        return users.findAssignableStaff(all, all ? Set.of("") : departments).stream()
                .map(u -> new StaffMember(u.getUserId(), u.displayName(), u.getEmail(), u.getUserType(),
                        u.getDepartmentCode()))
                .toList();
    }

    // ------------------------------------------------------------------------ comments
    @Transactional
    public RequestDetail comment(RequestAccess access, UUID id, String body, boolean internal) {
        AdminRequest request = readable(access, id);
        if (!access.canComment(request)) {
            throw ApiException.forbidden("You may not comment on this request.");
        }
        if (internal && !access.isStaffOn(request)) {
            throw ApiException.forbidden("Only staff can write internal comments.");
        }
        if (request.getStatus().isFinal()) {
            throw ApiException.conflict("A request in status " + request.getStatus() + " can no longer be commented.");
        }
        Instant now = clock.instant();
        RequestComment comment = comments.save(new RequestComment(request.getId(), access.userId(), body.strip(),
                internal, now));
        request.touch(now);
        outbox.append(Topics.REQUEST_EVENTS, request.getId(), RequestEvents.REQUEST_COMMENT_ADDED,
                new RequestEvents.RequestCommentAdded(request.getId(), request.getReference(),
                        request.getType().getCode(), request.getType().getLabel(), request.getRequesterId(),
                        request.getDepartmentCode(), request.getAssigneeId(), request.getStatus().name(),
                        comment.getId(), internal, access.userId()));
        // The requester's answer to "need more information" puts the request back under review.
        if (!internal && request.getStatus() == RequestStatus.NEED_MORE_INFORMATION && access.isRequester(request)) {
            changeStatus(request, access, RequestStatus.UNDER_REVIEW, null);
        }
        return detail(request, access);
    }

    // ------------------------------------------------------------------------ attachments
    @Transactional
    public RequestDetail addAttachment(RequestAccess access, UUID id, MultipartFile upload) {
        AdminRequest request = readable(access, id);
        if (!access.isRequester(request) && !access.canProcess(request)) {
            throw ApiException.forbidden("You may not add files to this request.");
        }
        if (request.getStatus().isFinal()) {
            throw ApiException.conflict("A request in status " + request.getStatus() + " can no longer change.");
        }
        if (attachments.countByRequestId(request.getId()) >= properties.attachments().maxPerRequest()) {
            throw ApiException.conflict("This request already has the maximum of "
                    + properties.attachments().maxPerRequest() + " files.");
        }
        Instant now = clock.instant();
        storeAttachment(request, upload, access.userId(), now);
        request.touch(now);
        return detail(request, access);
    }

    private void storeAttachment(AdminRequest request, MultipartFile upload, UUID by, Instant now) {
        StoredFile stored = files.store(upload);
        RequestAttachment attachment = attachments.save(new RequestAttachment(request.getId(), stored.storageKey(),
                stored.filename(), stored.contentType(), stored.sizeBytes(), stored.sha256(), by, now));
        outbox.append(Topics.REQUEST_EVENTS, request.getId(), RequestEvents.REQUEST_ATTACHMENT_ADDED,
                new RequestEvents.RequestAttachmentAdded(request.getId(), request.getReference(),
                        request.getType().getCode(), request.getType().getLabel(), request.getRequesterId(),
                        request.getDepartmentCode(), request.getAssigneeId(), request.getStatus().name(),
                        attachment.getId(), attachment.getFilename(), attachment.getContentType(),
                        attachment.getSizeBytes(), by));
    }

    @Transactional(readOnly = true)
    public FileDownload download(RequestAccess access, UUID id, UUID attachmentId) {
        AdminRequest request = readable(access, id);
        RequestAttachment a = attachments.findByIdAndRequestId(attachmentId, request.getId())
                .orElseThrow(() -> ApiException.notFound("Attachment not found."));
        return new FileDownload(a.getFilename(), a.getContentType(), a.getSizeBytes(), files.open(a.getStorageKey()));
    }

    // ------------------------------------------------------------------------ helpers
    private AdminRequest readable(RequestAccess access, UUID id) {
        return requests.findById(id).filter(access::canRead)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    private RequestDetail detail(AdminRequest r, RequestAccess access) {
        List<StatusChange> changes = history.findByRequestIdOrderByChangedAtAsc(r.getId());
        boolean staff = access.isStaffOn(r);
        List<RequestComment> visibleComments = staff ? comments.findByRequestIdOrderByCreatedAtAsc(r.getId())
                : comments.findByRequestIdAndInternalFalseOrderByCreatedAtAsc(r.getId());
        List<RequestAttachment> files = attachments.findByRequestIdOrderByUploadedAtAsc(r.getId());
        List<UUID> people = new ArrayList<>(List.of(r.getRequesterId()));
        people.add(r.getAssigneeId());
        changes.forEach(c -> people.add(c.getChangedBy()));
        visibleComments.forEach(c -> people.add(c.getAuthorId()));
        files.forEach(f -> people.add(f.getUploadedBy()));
        Directory.Names names = directory.names(people);

        boolean open = !r.getStatus().isFinal();
        Actions actions = new Actions(StatusWorkflow.allowed(r, access), open && access.canComment(r),
                open && access.canComment(r) && staff, open && access.canAssign(r),
                open && (access.isRequester(r) || access.canProcess(r)));
        return new RequestDetail(summary(r, names), r.getDescription(),
                changes.stream().map(c -> new HistoryEntry(c.getFromStatus(), c.getToStatus(),
                        names.ref(c.getChangedBy()), c.getReason(), c.getChangedAt())).toList(),
                visibleComments.stream().map(c -> new CommentView(c.getId(), names.ref(c.getAuthorId()), c.getBody(),
                        c.isInternal(), c.getCreatedAt())).toList(),
                files.stream().map(f -> new AttachmentView(f.getId(), f.getFilename(), f.getContentType(),
                        f.getSizeBytes(), f.getSha256(), names.ref(f.getUploadedBy()), f.getUploadedAt())).toList(),
                actions);
    }

    private static RequestSummary summary(AdminRequest r, Directory.Names names) {
        return new RequestSummary(r.getId(), r.getReference(), new TypeRef(r.getType().getCode(), r.getType().getLabel()),
                r.getSubject(), r.getStatus(), names.ref(r.getRequesterId()), names.ref(r.getAssigneeId()),
                r.getDepartmentCode(), r.getCreatedAt(), r.getUpdatedAt(), r.getClosedAt());
    }
}
