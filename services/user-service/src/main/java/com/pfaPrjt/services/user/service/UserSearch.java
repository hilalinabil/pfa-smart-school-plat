package com.pfaPrjt.services.user.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import com.pfaPrjt.services.user.entity.UserProfile;
import com.pfaPrjt.services.user.entity.UserType;

import jakarta.persistence.criteria.Predicate;

/** Directory search filters; every filter is optional. */
final class UserSearch {

    private UserSearch() {
    }

    static Specification<UserProfile> matching(String text, UserType type, String departmentCode) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (text != null && !text.isBlank()) {
                String pattern = "%" + escapeLike(text.trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("firstName")), pattern, '\\'),
                        cb.like(cb.lower(root.get("lastName")), pattern, '\\'),
                        cb.like(cb.lower(root.get("email")), pattern, '\\'),
                        cb.like(cb.lower(root.get("studentNumber")), pattern, '\\')));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("userType"), type));
            }
            if (departmentCode != null && !departmentCode.isBlank()) {
                predicates.add(cb.equal(root.get("department").get("code"), departmentCode));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
