package com.pfaPrjt.services.user.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.pfaPrjt.services.user.entity.UserType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Requests and responses of {@code /api/v1/users/**}. */
public final class UserDtos {

    public static final String CODE_PATTERN = "^[a-z0-9][a-z0-9_-]{0,99}$";
    public static final String PHONE_PATTERN = "^\\+?[0-9 ().-]{6,30}$";

    private UserDtos() {
    }

    /**
     * Registration by an administrator (README §7.4 step 1). {@code initialRoles} are passed on
     * to the Identity &amp; Access Service, which validates and assigns them.
     */
    public record CreateUserRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotNull UserType userType,
            @Pattern(regexp = CODE_PATTERN) String departmentCode,
            @Pattern(regexp = CODE_PATTERN) String programmeCode,
            @Size(max = 200) String staffUnit,
            @Size(max = 50) String studentNumber,
            @Pattern(regexp = PHONE_PATTERN) String phone,
            @Size(max = 10) List<@Valid @NotNull InitialRoleRequest> initialRoles) {
    }

    public record InitialRoleRequest(
            @NotNull UUID roleId,
            @Pattern(regexp = CODE_PATTERN) String departmentScope) {
    }

    /** Full replacement of the editable attributes by an administrator. The email cannot change. */
    public record UpdateUserRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotNull UserType userType,
            @Pattern(regexp = CODE_PATTERN) String departmentCode,
            @Pattern(regexp = CODE_PATTERN) String programmeCode,
            @Size(max = 200) String staffUnit,
            @Size(max = 50) String studentNumber,
            @Pattern(regexp = PHONE_PATTERN) String phone) {
    }

    /** What users may change themselves. Organisational data is managed by administrators. */
    public record UpdateMyProfileRequest(@Pattern(regexp = PHONE_PATTERN) String phone) {
    }

    public record CodeName(String code, String name) {
    }

    public record UserResponse(
            UUID id,
            String email,
            String firstName,
            String lastName,
            UserType userType,
            CodeName department,
            CodeName programme,
            String staffUnit,
            String studentNumber,
            String phone,
            String accountStatus,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record DepartmentResponse(String code, String name, List<CodeName> programmes) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
