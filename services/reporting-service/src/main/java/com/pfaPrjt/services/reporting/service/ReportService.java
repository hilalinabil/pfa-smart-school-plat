package com.pfaPrjt.services.reporting.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.reporting.config.ReportingProperties;
import com.pfaPrjt.services.reporting.dto.ReportDtos.AssistantStats;
import com.pfaPrjt.services.reporting.dto.ReportDtos.CodeCount;
import com.pfaPrjt.services.reporting.dto.ReportDtos.DayCount;
import com.pfaPrjt.services.reporting.dto.ReportDtos.DepartmentCount;
import com.pfaPrjt.services.reporting.dto.ReportDtos.DocumentStats;
import com.pfaPrjt.services.reporting.dto.ReportDtos.Overview;
import com.pfaPrjt.services.reporting.dto.ReportDtos.RequestStats;
import com.pfaPrjt.services.reporting.dto.ReportDtos.Scope;
import com.pfaPrjt.services.reporting.dto.ReportDtos.TypeCount;
import com.pfaPrjt.services.reporting.dto.ReportDtos.UserStats;

/**
 * Statistics from the read models. A department-scoped caller only gets the rows of their
 * departments (requests by handling department, documents by department, users by department);
 * with no department at all, every figure is zero.
 */
@Service
public class ReportService {

    static final List<String> REQUEST_STATUSES = List.of("SUBMITTED", "UNDER_REVIEW", "NEED_MORE_INFORMATION",
            "APPROVED", "REJECTED", "CLOSED", "CANCELLED");
    static final List<String> OPEN = List.of("SUBMITTED", "UNDER_REVIEW", "NEED_MORE_INFORMATION");
    static final List<String> INDEXING = List.of("PENDING", "INDEXED", "FAILED");
    static final List<String> USER_TYPES = List.of("STUDENT", "TEACHER", "STAFF");
    static final List<String> ACCOUNT_STATUSES = List.of("PENDING_ACTIVATION", "ACTIVE", "DEACTIVATED");

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ZoneId zone;

    public ReportService(JdbcClient jdbc, Clock clock, ReportingProperties properties) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.zone = properties.timeZone();
    }

    @Transactional(readOnly = true)
    public Overview overview(CallerScope scope, int days) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, zone);
        LocalDate firstDay = today.minusDays(days - 1L);
        Instant since = firstDay.atStartOfDay(zone).toInstant();
        Filter f = new Filter(scope);
        return new Overview(now, days, zone.getId(), new Scope(scope.all(), scope.departments()),
                requests(f, firstDay, today, since), documents(f), users(f),
                scope.all() ? assistant(firstDay, today, since) : null);
    }

    private RequestStats requests(Filter f, LocalDate firstDay, LocalDate today, Instant since) {
        Map<String, Long> byStatus = counts(REQUEST_STATUSES,
                f.query("SELECT status AS k, count(*) AS n FROM request_fact WHERE %s GROUP BY status"));
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long open = OPEN.stream().mapToLong(byStatus::get).sum();
        long unassigned = f.query("SELECT count(*) FROM request_fact WHERE %s AND assignee_id IS NULL"
                + " AND status IN ('SUBMITTED', 'UNDER_REVIEW', 'NEED_MORE_INFORMATION')").query(Long.class).single();
        Map<String, Object> decisions = f.query("""
                SELECT count(*) AS decided,
                       avg(extract(epoch FROM decided_at - submitted_at)) / 3600.0 AS hours
                FROM request_fact WHERE %s AND decided_at IS NOT NULL AND submitted_at IS NOT NULL
                """).query().singleRow();
        List<TypeCount> byType = f.query("""
                SELECT type_code, max(type_label) AS label, count(*) AS n FROM request_fact
                WHERE %s AND type_code IS NOT NULL GROUP BY type_code ORDER BY n DESC, type_code
                """).query((rs, i) -> new TypeCount(rs.getString(1), rs.getString(2), rs.getLong(3))).list();
        List<DepartmentCount> byDepartment = f.query("""
                SELECT department_code, count(*) AS n FROM request_fact WHERE %s
                GROUP BY department_code ORDER BY n DESC, department_code NULLS LAST
                """).query((rs, i) -> new DepartmentCount(rs.getString(1), rs.getLong(2))).list();
        Map<LocalDate, Long> perDay = new HashMap<>();
        f.query("""
                SELECT (submitted_at AT TIME ZONE :zone)::date AS d, count(*) AS n FROM request_fact
                WHERE %s AND submitted_at >= :since GROUP BY d
                """).param("zone", zone.getId()).param("since", Timestamp.from(since))
                .query((rs, i) -> perDay.put(rs.getObject(1, LocalDate.class), rs.getLong(2))).list();
        Number hours = (Number) decisions.get("hours");
        return new RequestStats(total, open, unassigned, ((Number) decisions.get("decided")).longValue(),
                hours == null ? null : Math.round(hours.doubleValue() * 100) / 100.0, byStatus, byType, byDepartment,
                days(perDay, firstDay, today));
    }

    private DocumentStats documents(Filter f) {
        Map<String, Long> byStatus = counts(INDEXING, f.query(
                "SELECT indexing_status AS k, count(*) AS n FROM document_fact WHERE %s AND NOT deleted"
                        + " AND indexing_status IS NOT NULL GROUP BY indexing_status"));
        long total = f.query("SELECT count(*) FROM document_fact WHERE %s AND NOT deleted AND uploaded_at IS NOT NULL")
                .query(Long.class).single();
        List<CodeCount> byCategory = f.query("""
                SELECT category_code, count(*) AS n FROM document_fact
                WHERE %s AND NOT deleted AND uploaded_at IS NOT NULL AND category_code IS NOT NULL
                GROUP BY category_code ORDER BY n DESC, category_code
                """).query((rs, i) -> new CodeCount(rs.getString(1), rs.getLong(2))).list();
        return new DocumentStats(total, byStatus, byCategory);
    }

    private UserStats users(Filter f) {
        Map<String, Long> byType = counts(USER_TYPES, f.query(
                "SELECT user_type AS k, count(*) AS n FROM user_fact WHERE %s AND user_type IS NOT NULL GROUP BY user_type"));
        Map<String, Long> byStatus = counts(ACCOUNT_STATUSES, f.query(
                "SELECT account_status AS k, count(*) AS n FROM user_fact WHERE %s AND user_type IS NOT NULL"
                        + " AND account_status IS NOT NULL GROUP BY account_status"));
        long total = byType.values().stream().mapToLong(Long::longValue).sum();
        return new UserStats(total, byType, byStatus);
    }

    private AssistantStats assistant(LocalDate firstDay, LocalDate today, Instant since) {
        Map<String, Object> row = jdbc.sql("""
                SELECT count(*) AS questions,
                       count(*) FILTER (WHERE answer_status = 'NO_CONTEXT') AS no_context,
                       round(avg(latency_ms)) AS latency
                FROM assistant_answer WHERE answered_at >= :since
                """).param("since", Timestamp.from(since)).query().singleRow();
        Map<LocalDate, Long> perDay = new HashMap<>();
        jdbc.sql("""
                SELECT (answered_at AT TIME ZONE :zone)::date AS d, count(*) AS n FROM assistant_answer
                WHERE answered_at >= :since GROUP BY d
                """).param("zone", zone.getId()).param("since", Timestamp.from(since))
                .query((rs, i) -> perDay.put(rs.getObject(1, LocalDate.class), rs.getLong(2))).list();
        Number latency = (Number) row.get("latency");
        return new AssistantStats(((Number) row.get("questions")).longValue(),
                ((Number) row.get("no_context")).longValue(), latency == null ? null : latency.longValue(),
                days(perDay, firstDay, today));
    }

    /** Every known key, in order (zero when absent), then any unexpected key the data holds. */
    private static Map<String, Long> counts(List<String> keys, JdbcClient.StatementSpec statement) {
        Map<String, Long> result = new LinkedHashMap<>();
        keys.forEach(k -> result.put(k, 0L));
        statement.query((rs, i) -> result.put(rs.getString("k"), rs.getLong("n"))).list();
        return result;
    }

    private static List<DayCount> days(Map<LocalDate, Long> counts, LocalDate firstDay, LocalDate today) {
        List<DayCount> result = new ArrayList<>();
        for (LocalDate d = firstDay; !d.isAfter(today); d = d.plusDays(1)) {
            result.add(new DayCount(d, counts.getOrDefault(d, 0L)));
        }
        return result;
    }

    /** The department condition of the caller, inserted at {@code %s} of each query. */
    private final class Filter {

        private final CallerScope scope;

        Filter(CallerScope scope) {
            this.scope = scope;
        }

        JdbcClient.StatementSpec query(String sql) {
            if (scope.all()) {
                return jdbc.sql(sql.formatted("TRUE"));
            }
            if (scope.departments().isEmpty()) {
                return jdbc.sql(sql.formatted("FALSE"));
            }
            return jdbc.sql(sql.formatted("department_code IN (:departments)"))
                    .param("departments", List.copyOf(scope.departments()));
        }
    }
}
