package com.pfaPrjt.services.user.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.user.dto.UserDtos.CodeName;
import com.pfaPrjt.services.user.dto.UserDtos.CreateUserRequest;
import com.pfaPrjt.services.user.dto.UserDtos.DepartmentResponse;
import com.pfaPrjt.services.user.dto.UserDtos.PageResponse;
import com.pfaPrjt.services.user.dto.UserDtos.UpdateUserRequest;
import com.pfaPrjt.services.user.dto.UserDtos.UserResponse;
import com.pfaPrjt.services.user.entity.AccountStatus;
import com.pfaPrjt.services.user.entity.Department;
import com.pfaPrjt.services.user.entity.Programme;
import com.pfaPrjt.services.user.entity.UserProfile;
import com.pfaPrjt.services.user.entity.UserType;
import com.pfaPrjt.services.user.error.ApiException;
import com.pfaPrjt.services.user.event.OutboxWriter;
import com.pfaPrjt.services.user.event.Topics;
import com.pfaPrjt.services.user.event.UserEvents;
import com.pfaPrjt.services.user.repository.DepartmentRepository;
import com.pfaPrjt.services.user.repository.ProgrammeRepository;
import com.pfaPrjt.services.user.repository.UserProfileRepository;

/** User directory: registration, search, profiles and organisational attributes. */
@Service
public class UserDirectoryService {

    private static final Logger log = LoggerFactory.getLogger(UserDirectoryService.class);

    private final UserProfileRepository users;
    private final DepartmentRepository departments;
    private final ProgrammeRepository programmes;
    private final OutboxWriter outbox;
    private final Clock clock;

    public UserDirectoryService(UserProfileRepository users, DepartmentRepository departments,
            ProgrammeRepository programmes, OutboxWriter outbox, Clock clock) {
        this.users = users;
        this.departments = departments;
        this.programmes = programmes;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * README §7.4 steps 1-2: stores the profile, generates the user ID and publishes
     * UserRegistered with the requested initial roles. The account itself is created
     * asynchronously by the Identity &amp; Access Service.
     */
    @Transactional
    public UserResponse register(CreateUserRequest request, UUID actor) {
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("A user with this email already exists.");
        }
        String studentNumber = blankToNull(request.studentNumber());
        if (studentNumber != null && users.existsByStudentNumber(studentNumber)) {
            throw ApiException.conflict("A user with this student number already exists.");
        }
        UserProfile.Organisation organisation = organisation(request.userType(), request.departmentCode(),
                request.programmeCode(), request.staffUnit(), studentNumber);
        UserProfile.PersonalData personal = new UserProfile.PersonalData(request.firstName().trim(),
                request.lastName().trim(), blankToNull(request.phone()));

        UserProfile user = users.save(new UserProfile(email, organisation, personal, actor, clock.instant()));

        List<UserEvents.InitialRole> initialRoles = request.initialRoles() == null ? List.of()
                : request.initialRoles().stream()
                        .map(role -> new UserEvents.InitialRole(role.roleId(), blankToNull(role.departmentScope())))
                        .distinct()
                        .toList();
        outbox.append(Topics.USER_EVENTS, user.getId(), UserEvents.USER_REGISTERED,
                new UserEvents.UserRegistered(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                        user.getUserType().name(), codeOf(user.getDepartment()), codeOf(user.getProgramme()),
                        initialRoles, actor));
        log.info("User {} registered by {}", user.getId(), actor);
        return toResponse(user);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> search(String text, UserType type, String departmentCode, Pageable pageable) {
        Page<UserProfile> page = users.findAll(UserSearch.matching(text, type, departmentCode), pageable);
        return new PageResponse<>(page.getContent().stream().map(UserDirectoryService::toResponse).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID userId) {
        return toResponse(find(userId));
    }

    @Transactional
    public UserResponse update(UUID userId, UpdateUserRequest request, UUID actor) {
        UserProfile user = find(userId);
        String studentNumber = blankToNull(request.studentNumber());
        if (studentNumber != null && users.existsByStudentNumberExcluding(studentNumber, userId)) {
            throw ApiException.conflict("A user with this student number already exists.");
        }
        Map<String, Object> before = snapshot(user);
        user.apply(
                organisation(request.userType(), request.departmentCode(), request.programmeCode(),
                        request.staffUnit(), studentNumber),
                new UserProfile.PersonalData(request.firstName().trim(), request.lastName().trim(),
                        blankToNull(request.phone())),
                clock.instant());
        publishUpdated(user, before, actor);
        return toResponse(user);
    }

    /** Self-service: the user may change their own contact data only. */
    @Transactional
    public UserResponse updateContact(UUID userId, String phone) {
        UserProfile user = find(userId);
        Map<String, Object> before = snapshot(user);
        user.updateContact(blankToNull(phone), clock.instant());
        publishUpdated(user, before, userId);
        return toResponse(user);
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> departments() {
        Map<String, List<CodeName>> byDepartment = programmes.findAllByOrderByNameAsc().stream()
                .collect(Collectors.groupingBy(Programme::getDepartmentCode,
                        Collectors.mapping(p -> new CodeName(p.getCode(), p.getName()), Collectors.toList())));
        return departments.findAllByOrderByNameAsc().stream()
                .map(d -> new DepartmentResponse(d.getCode(), d.getName(),
                        byDepartment.getOrDefault(d.getCode(), List.of())))
                .toList();
    }

    /** Called by the identity.events consumer, inside its transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyAccountStatus(UUID userId, AccountStatus status) {
        users.findById(userId).ifPresentOrElse(
                user -> user.changeAccountStatus(status),
                () -> log.warn("Account status {} received for unknown user {}; ignored", status, userId));
    }

    // ------------------------------------------------------------ helpers

    private UserProfile find(UUID userId) {
        return users.findDetailedById(userId).orElseThrow(() -> ApiException.notFound("User not found."));
    }

    /**
     * Rules: a student belongs to a programme (its department is derived from it); teachers and
     * staff have no programme and no student number; students have no staff unit.
     */
    private UserProfile.Organisation organisation(UserType type, String departmentCode, String programmeCode,
            String staffUnit, String studentNumber) {
        Department department = blankToNull(departmentCode) == null ? null
                : departments.findById(departmentCode)
                        .orElseThrow(() -> ApiException.badRequest("Unknown department: " + departmentCode));
        Programme programme = blankToNull(programmeCode) == null ? null
                : programmes.findById(programmeCode)
                        .orElseThrow(() -> ApiException.badRequest("Unknown programme: " + programmeCode));

        if (type == UserType.STUDENT) {
            if (programme == null) {
                throw ApiException.badRequest("A student must belong to a programme.");
            }
            if (department != null && !department.getCode().equals(programme.getDepartmentCode())) {
                throw ApiException.badRequest("The programme does not belong to this department.");
            }
            if (blankToNull(staffUnit) != null) {
                throw ApiException.badRequest("A student has no staff unit.");
            }
            department = departments.getReferenceById(programme.getDepartmentCode());
        } else {
            if (programme != null) {
                throw ApiException.badRequest("Only students belong to a programme.");
            }
            if (studentNumber != null) {
                throw ApiException.badRequest("Only students have a student number.");
            }
        }
        return new UserProfile.Organisation(type, department, programme, blankToNull(staffUnit), studentNumber);
    }

    private void publishUpdated(UserProfile user, Map<String, Object> before, UUID actor) {
        Map<String, Object> after = snapshot(user);
        List<String> changed = new ArrayList<>();
        after.forEach((field, value) -> {
            if (!Objects.equals(before.get(field), value)) {
                changed.add(field);
            }
        });
        if (changed.isEmpty()) {
            return;
        }
        outbox.append(Topics.USER_EVENTS, user.getId(), UserEvents.USER_PROFILE_UPDATED,
                new UserEvents.UserProfileUpdated(user.getId(), user.getEmail(), user.getFirstName(),
                        user.getLastName(), user.getUserType().name(), codeOf(user.getDepartment()),
                        codeOf(user.getProgramme()), user.getStaffUnit(), changed, actor));
    }

    private static Map<String, Object> snapshot(UserProfile user) {
        Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("firstName", user.getFirstName());
        values.put("lastName", user.getLastName());
        values.put("userType", user.getUserType());
        values.put("departmentCode", codeOf(user.getDepartment()));
        values.put("programmeCode", codeOf(user.getProgramme()));
        values.put("staffUnit", user.getStaffUnit());
        values.put("studentNumber", user.getStudentNumber());
        values.put("phone", user.getPhone());
        return values;
    }

    static UserResponse toResponse(UserProfile user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                user.getUserType(),
                user.getDepartment() == null ? null
                        : new CodeName(user.getDepartment().getCode(), user.getDepartment().getName()),
                user.getProgramme() == null ? null
                        : new CodeName(user.getProgramme().getCode(), user.getProgramme().getName()),
                user.getStaffUnit(), user.getStudentNumber(), user.getPhone(), user.getAccountStatus().name(),
                user.getCreatedAt(), user.getUpdatedAt());
    }

    private static String codeOf(Department department) {
        return department == null ? null : department.getCode();
    }

    private static String codeOf(Programme programme) {
        return programme == null ? null : programme.getCode();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
