package com.pfaPrjt.services.reporting.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.reporting.dto.ReportDtos.Overview;
import com.pfaPrjt.services.reporting.service.CallerScope;
import com.pfaPrjt.services.reporting.service.ReportService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Dashboard statistics (README §4.6, §8.1: report:read:department, report:read:all). */
@RestController
@RequestMapping("/api/v1/reports")
@PreAuthorize("hasAnyAuthority('report:read:all', 'report:read:department')")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    /** Current figures, plus per-day series over the last {@code days} days (today included). */
    @GetMapping("/overview")
    public Overview overview(@RequestParam(defaultValue = "30") @Min(7) @Max(365) int days,
            @AuthenticationPrincipal Jwt jwt) {
        return service.overview(CallerScope.from(jwt), days);
    }
}
