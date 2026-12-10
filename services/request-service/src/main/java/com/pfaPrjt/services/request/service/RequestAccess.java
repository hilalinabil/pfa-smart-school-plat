package com.pfaPrjt.services.request.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.oauth2.jwt.Jwt;

import com.pfaPrjt.services.request.entity.AdminRequest;

import jakarta.persistence.criteria.Predicate;

/**
 * What the caller may do with requests (README §8.1), from the token only: permissions
 * ({@code perms}) and department scopes ({@code scopes.department}).
 *
 * <ul>
 * <li><b>Read</b>: own requests ({@code request:read:own}), requests assigned to them
 * ({@code :assigned}), requests of their departments ({@code :department}), every request
 * ({@code :all}). Anything else is reported as not found.</li>
 * <li><b>Staff</b> on a request = sees it through assigned, department or all. Only staff can
 * process ({@code request:process}), see and write internal comments.</li>
 * <li><b>Assign</b> ({@code request:assign}): on requests of their departments, or any with
 * {@code request:read:all}.</li>
 * </ul>
 * A department-scoped permission held without any department in the token gives nothing
 * (least privilege), and a request without a department is only visible with {@code :all}.
 */
public record RequestAccess(UUID userId, Set<String> permissions, Set<String> departments) {

    public static final String CREATE = "request:create";
    public static final String READ_OWN = "request:read:own";
    public static final String READ_ASSIGNED = "request:read:assigned";
    public static final String READ_DEPARTMENT = "request:read:department";
    public static final String READ_ALL = "request:read:all";
    public static final String PROCESS = "request:process";
    public static final String ASSIGN = "request:assign";
    public static final String COMMENT = "request:comment";
    public static final String CONFIGURE = "platform:configure";

    public static RequestAccess from(Jwt jwt) {
        List<String> perms = jwt.getClaimAsStringList("perms");
        Set<String> departments = Set.of();
        Map<String, Object> scopes = jwt.getClaimAsMap("scopes");
        if (scopes != null && scopes.get("department") instanceof Collection<?> values) {
            departments = values.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        }
        return new RequestAccess(UUID.fromString(jwt.getSubject()), perms == null ? Set.of() : Set.copyOf(perms),
                departments);
    }

    public boolean has(String permission) {
        return permissions.contains(permission);
    }

    public boolean isRequester(AdminRequest r) {
        return has(READ_OWN) && userId.equals(r.getRequesterId());
    }

    public boolean isStaffOn(AdminRequest r) {
        return has(READ_ALL)
                || (has(READ_ASSIGNED) && userId.equals(r.getAssigneeId()))
                || coversDepartment(r.getDepartmentCode());
    }

    public boolean canRead(AdminRequest r) {
        return isRequester(r) || isStaffOn(r);
    }

    public boolean canProcess(AdminRequest r) {
        return has(PROCESS) && isStaffOn(r);
    }

    public boolean canAssign(AdminRequest r) {
        return has(ASSIGN) && (has(READ_ALL) || coversDepartment(r.getDepartmentCode()));
    }

    public boolean canComment(AdminRequest r) {
        return has(COMMENT) && canRead(r);
    }

    private boolean coversDepartment(String departmentCode) {
        return has(READ_DEPARTMENT) && departmentCode != null && departments.contains(departmentCode);
    }

    /** The requests this caller may read, as a query condition (checked in the database). */
    public Specification<AdminRequest> readable() {
        return (root, query, cb) -> {
            if (has(READ_ALL)) {
                return cb.conjunction();
            }
            List<Predicate> any = new ArrayList<>();
            if (has(READ_OWN)) {
                any.add(cb.equal(root.get("requesterId"), userId));
            }
            if (has(READ_ASSIGNED)) {
                any.add(cb.equal(root.get("assigneeId"), userId));
            }
            if (has(READ_DEPARTMENT) && !departments.isEmpty()) {
                any.add(root.get("departmentCode").in(departments));
            }
            return any.isEmpty() ? cb.disjunction() : cb.or(any.toArray(Predicate[]::new));
        };
    }
}
