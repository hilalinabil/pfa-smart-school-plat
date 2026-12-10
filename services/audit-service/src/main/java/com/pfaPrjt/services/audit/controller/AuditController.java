package com.pfaPrjt.services.audit.controller;

import java.time.Instant;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.audit.dto.AuditDtos.AuditEntry;
import com.pfaPrjt.services.audit.dto.AuditDtos.AuditQuery;
import com.pfaPrjt.services.audit.dto.AuditDtos.PageResponse;
import com.pfaPrjt.services.audit.service.AuditQueryService;
import com.pfaPrjt.services.audit.service.CallerScope;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Read-only search of the audit log (README §8.1: audit:read:department, audit:read:all). */
@RestController
@RequestMapping("/api/v1/audit/events")
@PreAuthorize("hasAnyAuthority('audit:read:all', 'audit:read:department')")
public class AuditController {

    private final AuditQueryService service;

    public AuditController(AuditQueryService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<AuditEntry> search(@RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String subjectId, @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String departmentCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size, @AuthenticationPrincipal Jwt jwt) {
        return service.search(CallerScope.from(jwt),
                new AuditQuery(actorId, subjectId, eventType, departmentCode, from, to), page, size);
    }

    @GetMapping("/{id}")
    public AuditEntry get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CallerScope.from(jwt), id);
    }
}
