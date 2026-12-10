package com.pfaPrjt.services.audit.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.audit.dto.AuditDtos.AuditEntry;
import com.pfaPrjt.services.audit.dto.AuditDtos.AuditQuery;
import com.pfaPrjt.services.audit.dto.AuditDtos.PageResponse;
import com.pfaPrjt.services.audit.entity.AuditRecord;
import com.pfaPrjt.services.audit.error.ApiException;
import com.pfaPrjt.services.audit.repository.AuditRecordRepository;

import jakarta.persistence.criteria.Predicate;
import tools.jackson.databind.json.JsonMapper;

/** Search of the audit log, always limited to the caller's scope (checked in the query itself). */
@Service
public class AuditQueryService {

    private final AuditRecordRepository records;
    private final JsonMapper jsonMapper;

    public AuditQueryService(AuditRecordRepository records, JsonMapper jsonMapper) {
        this.records = records;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEntry> search(CallerScope scope, AuditQuery query, int page, int size) {
        if (query.from() != null && query.to() != null && query.from().isAfter(query.to())) {
            throw ApiException.badRequest("'from' must be before 'to'");
        }
        Page<AuditRecord> result = records.findAll(specification(scope, query),
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"))));
        return new PageResponse<>(result.map(this::entry).getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AuditEntry get(CallerScope scope, UUID id) {
        AuditRecord record = records.findById(id)
                .filter(r -> scope.all() || (r.getDepartmentCode() != null
                        && scope.departments().contains(r.getDepartmentCode())))
                .orElseThrow(() -> ApiException.notFound("Audit entry not found"));
        return entry(record);
    }

    private static Specification<AuditRecord> specification(CallerScope scope, AuditQuery q) {
        return (root, cq, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (!scope.all()) {
                // Department readers: only entries of their departments (none if they have none).
                where.add(scope.departments().isEmpty() ? cb.disjunction()
                        : root.get("departmentCode").in(scope.departments()));
            }
            if (q.actorId() != null) {
                where.add(cb.equal(root.get("actorId"), q.actorId()));
            }
            if (q.subjectId() != null) {
                where.add(cb.equal(root.get("subjectId"), q.subjectId()));
            }
            if (q.eventType() != null) {
                where.add(cb.equal(root.get("eventType"), q.eventType()));
            }
            if (q.departmentCode() != null) {
                where.add(cb.equal(root.get("departmentCode"), q.departmentCode()));
            }
            if (q.from() != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), q.from()));
            }
            if (q.to() != null) {
                where.add(cb.lessThan(root.get("occurredAt"), q.to()));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    private AuditEntry entry(AuditRecord r) {
        return new AuditEntry(r.getId(), r.getEventId(), r.getEventType(), r.getEventVersion(), r.getSourceTopic(),
                r.getProducer(), r.getActorId(), r.getSubjectType(), r.getSubjectId(), r.getDepartmentCode(),
                r.getCorrelationId(), r.getOccurredAt(), r.getRecordedAt(), jsonMapper.readTree(r.getDetails()));
    }
}
