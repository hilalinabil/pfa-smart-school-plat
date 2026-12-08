package com.pfaPrjt.services.document.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import com.pfaPrjt.services.document.entity.Document;
import com.pfaPrjt.services.document.entity.DocumentStatus;
import com.pfaPrjt.services.document.entity.IndexingStatus;
import com.pfaPrjt.services.document.entity.Visibility;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Listing filters. The access rules of {@link CallerAccess#canRead} are applied in the query
 * itself, so a page never contains a document the caller may not read and the totals are right.
 */
public final class DocumentSearch {

    private DocumentSearch() {
    }

    public record Filters(String text, String categoryCode, String departmentCode, Visibility visibility,
            IndexingStatus indexingStatus) {
    }

    static Specification<Document> visibleTo(CallerAccess caller, Filters filters) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), DocumentStatus.ACTIVE));
            predicates.add(readable(caller, root, cb));
            if (hasText(filters.text())) {
                String pattern = "%" + escapeLike(filters.text().trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\')));
            }
            if (hasText(filters.categoryCode())) {
                predicates.add(cb.equal(root.get("category").get("code"), filters.categoryCode()));
            }
            if (hasText(filters.departmentCode())) {
                predicates.add(cb.equal(root.get("departmentCode"), filters.departmentCode()));
            }
            if (filters.visibility() != null) {
                predicates.add(cb.equal(root.get("visibility"), filters.visibility()));
            }
            if (filters.indexingStatus() != null) {
                predicates.add(cb.equal(root.get("indexingStatus"), filters.indexingStatus()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** Same rule as {@link CallerAccess#canRead}, as a query predicate. */
    private static Predicate readable(CallerAccess caller, Root<Document> root, CriteriaBuilder cb) {
        boolean readsPublic = caller.has(CallerAccess.READ_PUBLIC) || caller.has(CallerAccess.READ_RESTRICTED);
        Predicate isPublic = cb.equal(root.get("visibility"), Visibility.PUBLIC);
        if (!caller.has(CallerAccess.READ_RESTRICTED)) {
            return readsPublic ? isPublic : cb.disjunction();
        }
        if (!caller.limitedToDepartments()) {
            return cb.conjunction();
        }
        return cb.or(isPublic,
                cb.isNull(root.get("departmentCode")),
                root.get("departmentCode").in(caller.departments()));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
