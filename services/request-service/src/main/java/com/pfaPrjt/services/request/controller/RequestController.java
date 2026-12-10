package com.pfaPrjt.services.request.controller;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.pfaPrjt.services.request.dto.RequestDtos.AssignForm;
import com.pfaPrjt.services.request.dto.RequestDtos.CommentForm;
import com.pfaPrjt.services.request.dto.RequestDtos.FileDownload;
import com.pfaPrjt.services.request.dto.RequestDtos.NewRequestForm;
import com.pfaPrjt.services.request.dto.RequestDtos.NewRequestType;
import com.pfaPrjt.services.request.dto.RequestDtos.PageResponse;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestDetail;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestFilter;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestSummary;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestTypeForm;
import com.pfaPrjt.services.request.dto.RequestDtos.RequestTypeView;
import com.pfaPrjt.services.request.dto.RequestDtos.StaffMember;
import com.pfaPrjt.services.request.dto.RequestDtos.TransitionForm;
import com.pfaPrjt.services.request.dto.RequestDtos.View;
import com.pfaPrjt.services.request.entity.RequestStatus;
import com.pfaPrjt.services.request.service.RequestAccess;
import com.pfaPrjt.services.request.service.RequestService;
import com.pfaPrjt.services.request.service.RequestTypeService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Administrative requests (contracts/openapi/request-service.yaml). Fine-grained checks: RequestAccess. */
@RestController
@RequestMapping("/api/v1/requests")
public class RequestController {

    private static final String ID = "{id:[0-9a-fA-F-]{36}}";
    private static final String ANY_READ = "hasAnyAuthority('request:read:own', 'request:read:assigned',"
            + " 'request:read:department', 'request:read:all')";

    private final RequestService requests;
    private final RequestTypeService types;

    public RequestController(RequestService requests, RequestTypeService types) {
        this.requests = requests;
        this.types = types;
    }

    // ------------------------------------------------------------------ types
    /** Active types for everyone signed in; with includeInactive, all of them (platform:configure). */
    @GetMapping("/types")
    public List<RequestTypeView> types(@RequestParam(defaultValue = "false") boolean includeInactive,
            @AuthenticationPrincipal Jwt jwt) {
        return types.list(includeInactive && RequestAccess.from(jwt).has(RequestAccess.CONFIGURE));
    }

    @PostMapping("/types")
    @PreAuthorize("hasAuthority('platform:configure')")
    public ResponseEntity<RequestTypeView> createType(@Valid @RequestBody NewRequestType body) {
        RequestTypeView created = types.create(body.code(), body.details());
        return ResponseEntity.created(URI.create("/api/v1/requests/types/" + created.code())).body(created);
    }

    @PutMapping("/types/{code}")
    @PreAuthorize("hasAuthority('platform:configure')")
    public RequestTypeView updateType(@PathVariable String code, @Valid @RequestBody RequestTypeForm body) {
        return types.update(code, body);
    }

    // ------------------------------------------------------------------ requests
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('request:create')")
    public ResponseEntity<RequestDetail> submit(@Valid @ModelAttribute NewRequestForm form,
            @RequestPart(name = "files", required = false) List<MultipartFile> files, @AuthenticationPrincipal Jwt jwt) {
        RequestDetail created = requests.submit(RequestAccess.from(jwt), form, files);
        return ResponseEntity.created(URI.create("/api/v1/requests/" + created.summary().id())).body(created);
    }

    @GetMapping
    @PreAuthorize(ANY_READ)
    public PageResponse<RequestSummary> list(@RequestParam(defaultValue = "ALL") View view,
            @RequestParam(required = false) RequestStatus status, @RequestParam(required = false) String typeCode,
            @RequestParam(required = false) String departmentCode, @RequestParam(required = false) Boolean unassigned,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, @AuthenticationPrincipal Jwt jwt) {
        return requests.list(RequestAccess.from(jwt),
                new RequestFilter(view, status, typeCode, departmentCode, unassigned), page, size);
    }

    @GetMapping("/" + ID)
    @PreAuthorize(ANY_READ)
    public RequestDetail get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return requests.get(RequestAccess.from(jwt), id);
    }

    @PostMapping("/" + ID + "/transitions")
    @PreAuthorize(ANY_READ)
    public RequestDetail transition(@PathVariable UUID id, @Valid @RequestBody TransitionForm body,
            @AuthenticationPrincipal Jwt jwt) {
        return requests.transition(RequestAccess.from(jwt), id, body.status(), body.reason());
    }

    @PutMapping("/" + ID + "/assignee")
    @PreAuthorize("hasAuthority('request:assign')")
    public RequestDetail assign(@PathVariable UUID id, @RequestBody AssignForm body, @AuthenticationPrincipal Jwt jwt) {
        return requests.assign(RequestAccess.from(jwt), id, body.assigneeId());
    }

    @GetMapping("/staff")
    @PreAuthorize("hasAuthority('request:assign')")
    public List<StaffMember> staff(@RequestParam(required = false) String departmentCode,
            @AuthenticationPrincipal Jwt jwt) {
        return requests.assignableStaff(RequestAccess.from(jwt), departmentCode);
    }

    @PostMapping("/" + ID + "/comments")
    @PreAuthorize("hasAuthority('request:comment')")
    public ResponseEntity<RequestDetail> comment(@PathVariable UUID id, @Valid @RequestBody CommentForm body,
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(201).body(requests.comment(RequestAccess.from(jwt), id, body.body(), body.internal()));
    }

    @PostMapping(path = "/" + ID + "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(ANY_READ)
    public ResponseEntity<RequestDetail> addAttachment(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(201).body(requests.addAttachment(RequestAccess.from(jwt), id, file));
    }

    @GetMapping("/" + ID + "/attachments/{attachmentId}/content")
    @PreAuthorize(ANY_READ)
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id, @PathVariable UUID attachmentId,
            @AuthenticationPrincipal Jwt jwt) {
        FileDownload file = requests.download(RequestAccess.from(jwt), id, attachmentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(file.content()));
    }
}
