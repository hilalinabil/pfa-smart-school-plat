package com.pfaPrjt.services.document.controller;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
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

import com.pfaPrjt.services.document.dto.DocumentDtos.ChangeAccessRequest;
import com.pfaPrjt.services.document.dto.DocumentDtos.DocumentResponse;
import com.pfaPrjt.services.document.dto.DocumentDtos.PageResponse;
import com.pfaPrjt.services.document.dto.DocumentDtos.UpdateDocumentRequest;
import com.pfaPrjt.services.document.dto.DocumentDtos.UploadDocumentForm;
import com.pfaPrjt.services.document.dto.DocumentDtos.VersionResponse;
import com.pfaPrjt.services.document.entity.IndexingStatus;
import com.pfaPrjt.services.document.entity.Visibility;
import com.pfaPrjt.services.document.service.CallerAccess;
import com.pfaPrjt.services.document.service.DocumentSearch;
import com.pfaPrjt.services.document.service.DocumentService;
import com.pfaPrjt.services.document.service.DocumentService.FileDownload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Documents. {@code @PreAuthorize} checks the permission; {@link CallerAccess} then applies the
 * per-document rules (visibility, department).
 */
@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    /** Keeps /categories from being read as a document ID. */
    static final String ID = "{id:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}";

    private final DocumentService documents;

    public DocumentController(DocumentService documents) {
        this.documents = documents;
    }

    /**
     * Multipart upload: a {@code file} part plus form fields {@code title}, {@code description},
     * {@code categoryCode}, {@code visibility} (PUBLIC | RESTRICTED) and {@code departmentCode}.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('document:upload')")
    public ResponseEntity<DocumentResponse> upload(@Valid @ModelAttribute UploadDocumentForm form,
            @RequestPart("file") MultipartFile file, @AuthenticationPrincipal Jwt jwt) {
        DocumentResponse created = documents.upload(form, file, CallerAccess.from(jwt));
        return ResponseEntity.created(URI.create("/api/v1/documents/" + created.id())).body(created);
    }

    /** Active documents the caller may read, filtered; most recently updated first. */
    @GetMapping
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public PageResponse<DocumentResponse> search(
            @RequestParam(required = false) @Size(max = 200) String q,
            @RequestParam(required = false) @Size(max = 100) String category,
            @RequestParam(required = false) @Size(max = 100) String department,
            @RequestParam(required = false) Visibility visibility,
            @RequestParam(required = false) IndexingStatus indexingStatus,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal Jwt jwt) {
        return documents.search(new DocumentSearch.Filters(q, category, department, visibility, indexingStatus),
                CallerAccess.from(jwt), PageRequest.of(page, size, Sort.by(Sort.Order.desc("updatedAt"),
                        Sort.Order.asc("id"))));
    }

    @GetMapping("/" + ID)
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public DocumentResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return documents.get(id, CallerAccess.from(jwt));
    }

    @PutMapping("/" + ID)
    @PreAuthorize("hasAuthority('document:update')")
    public DocumentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDocumentRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return documents.update(id, request, CallerAccess.from(jwt));
    }

    @PutMapping("/" + ID + "/access")
    @PreAuthorize("hasAuthority('document:manage-access')")
    public DocumentResponse changeAccess(@PathVariable UUID id, @Valid @RequestBody ChangeAccessRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return documents.changeAccess(id, request, CallerAccess.from(jwt));
    }

    @DeleteMapping("/" + ID)
    @PreAuthorize("hasAuthority('document:delete')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        documents.delete(id, CallerAccess.from(jwt));
        return ResponseEntity.noContent().build();
    }

    /** Multipart with a {@code file} part: the new file becomes the current version. */
    @PostMapping(path = "/" + ID + "/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('document:update')")
    public ResponseEntity<DocumentResponse> addVersion(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal Jwt jwt) {
        DocumentResponse updated = documents.addVersion(id, file, CallerAccess.from(jwt));
        return ResponseEntity.created(URI.create("/api/v1/documents/" + id + "/versions/"
                + updated.currentVersion().number())).body(updated);
    }

    /** Resubmits a document whose indexing FAILED (409 otherwise). */
    @PostMapping("/" + ID + "/reindex")
    @PreAuthorize("hasAuthority('document:update')")
    public DocumentResponse reindex(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return documents.retryIndexing(id, CallerAccess.from(jwt));
    }

    @GetMapping("/" + ID + "/versions")
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public List<VersionResponse> versions(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return documents.versions(id, CallerAccess.from(jwt));
    }

    @GetMapping("/" + ID + "/versions/{number:[0-9]{1,9}}/content")
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public ResponseEntity<InputStreamResource> downloadVersion(@PathVariable UUID id, @PathVariable int number,
            @AuthenticationPrincipal Jwt jwt) {
        return send(documents.download(id, number, CallerAccess.from(jwt)));
    }

    /** The current file, as an attachment with its original name. */
    @GetMapping("/" + ID + "/content")
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return send(documents.download(id, CallerAccess.from(jwt)));
    }

    private static ResponseEntity<InputStreamResource> send(FileDownload file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(file.content().open()));
    }
}
