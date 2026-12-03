package com.pfaPrjt.services.user.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.user.dto.UserDtos.CreateUserRequest;
import com.pfaPrjt.services.user.dto.UserDtos.DepartmentResponse;
import com.pfaPrjt.services.user.dto.UserDtos.PageResponse;
import com.pfaPrjt.services.user.dto.UserDtos.UpdateMyProfileRequest;
import com.pfaPrjt.services.user.dto.UserDtos.UpdateUserRequest;
import com.pfaPrjt.services.user.dto.UserDtos.UserResponse;
import com.pfaPrjt.services.user.entity.UserType;
import com.pfaPrjt.services.user.service.UserDirectoryService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * User directory and profiles. Checks permissions, never role names (README §8.1);
 * {@code :own} permissions are checked against the token subject.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    /** Keeps /departments and /me from being read as a user ID. */
    private static final String ID = "{userId:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}";

    private final UserDirectoryService directory;

    public UserController(UserDirectoryService directory) {
        this.directory = directory;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('user:create')")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody CreateUserRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        UserResponse created = directory.register(request, subject(jwt));
        return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('user:read:all')")
    public PageResponse<UserResponse> search(
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UserType type,
            @RequestParam(required = false) @Size(max = 100) String department,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return directory.search(q, type, department,
                PageRequest.of(page, size, Sort.by("lastName", "firstName", "id")));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('user:read:own')")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return directory.get(subject(jwt));
    }

    @PatchMapping("/me")
    @PreAuthorize("hasAuthority('user:update:own')")
    public UserResponse updateMe(@Valid @RequestBody UpdateMyProfileRequest request, @AuthenticationPrincipal Jwt jwt) {
        return directory.updateContact(subject(jwt), request.phone());
    }

    /** Anyone with user:read:all, or the user themselves with user:read:own (ownership check). */
    @GetMapping("/" + ID)
    @PreAuthorize("hasAuthority('user:read:all') or (hasAuthority('user:read:own') and #userId.toString() == authentication.name)")
    public UserResponse get(@PathVariable UUID userId) {
        return directory.get(userId);
    }

    @PutMapping("/" + ID)
    @PreAuthorize("hasAuthority('user:update:all')")
    public UserResponse update(@PathVariable UUID userId, @Valid @RequestBody UpdateUserRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return directory.update(userId, request, subject(jwt));
    }

    /** Reference data for forms (any signed-in user). */
    @GetMapping("/departments")
    public List<DepartmentResponse> departments() {
        return directory.departments();
    }

    private static UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
