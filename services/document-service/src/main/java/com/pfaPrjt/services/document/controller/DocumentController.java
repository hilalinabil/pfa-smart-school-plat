package com.pfaPrjt.services.document.controller;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.pfaPrjt.services.document.dto.DocumentDtos.DocumentResponse;
import com.pfaPrjt.services.document.dto.DocumentDtos.UploadDocumentForm;
import com.pfaPrjt.services.document.service.CallerAccess;
import com.pfaPrjt.services.document.service.DocumentService;
import com.pfaPrjt.services.document.service.DocumentService.FileDownload;

import jakarta.validation.Valid;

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

    @GetMapping("/" + ID)
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public DocumentResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return documents.get(id, CallerAccess.from(jwt));
    }

    /** The current file, as an attachment with its original name. */
    @GetMapping("/" + ID + "/content")
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        FileDownload file = documents.download(id, CallerAccess.from(jwt));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(file.content().open()));
    }
}
