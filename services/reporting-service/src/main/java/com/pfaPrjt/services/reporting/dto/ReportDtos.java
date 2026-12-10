package com.pfaPrjt.services.reporting.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Answer of {@code GET /api/v1/reports/overview} (contracts/openapi/reporting-service.yaml). */
public final class ReportDtos {

    public record Overview(Instant generatedAt, int periodDays, String timeZone, Scope scope,
            RequestStats requests, DocumentStats documents, UserStats users, AssistantStats assistant) {
    }

    public record Scope(boolean all, Set<String> departments) {
    }

    public record RequestStats(long total, long open, long unassigned, long decided, Double averageDecisionHours,
            Map<String, Long> byStatus, List<TypeCount> byType, List<DepartmentCount> byDepartment,
            List<DayCount> submittedPerDay) {
    }

    public record DocumentStats(long total, Map<String, Long> byIndexingStatus, List<CodeCount> byCategory) {
    }

    public record UserStats(long total, Map<String, Long> byType, Map<String, Long> byAccountStatus) {
    }

    /** Only with report:read:all: assistant answers are not tied to a department. */
    public record AssistantStats(long questions, long noContext, Long averageLatencyMs, List<DayCount> perDay) {
    }

    public record TypeCount(String code, String label, long count) {
    }

    public record DepartmentCount(String departmentCode, long count) {
    }

    public record CodeCount(String code, long count) {
    }

    public record DayCount(LocalDate date, long count) {
    }

    private ReportDtos() {
    }
}
