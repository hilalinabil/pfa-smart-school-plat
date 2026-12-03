package com.pfaPrjt.services.identity.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.identity.dto.AccessDtos.AccountResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.AssignmentRequest;
import com.pfaPrjt.services.identity.dto.AccessDtos.AssignmentResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.PermissionResponse;
import com.pfaPrjt.services.identity.dto.AccessDtos.RoleRequest;
import com.pfaPrjt.services.identity.dto.AccessDtos.RoleResponse;
import com.pfaPrjt.services.identity.service.AccessAdminService;

import jakarta.validation.Valid;

/**
 * Administration of the access model. Every endpoint checks a permission, never a role
 * name (README §8.1).
 */
@RestController
@RequestMapping("/api/v1/access")
public class AccessController {

    private final AccessAdminService service;

    public AccessController(AccessAdminService service) {
        this.service = service;
    }

    // ------------------------------------------------------------ permissions and roles

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('role:read')")
    public List<PermissionResponse> permissions() {
        return service.listPermissions();
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('role:read')")
    public List<RoleResponse> roles() {
        return service.listRoles();
    }

    @GetMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('role:read')")
    public RoleResponse role(@PathVariable UUID roleId) {
        return service.getRole(roleId);
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('role:manage')")
    public ResponseEntity<RoleResponse> createRole(@Valid @RequestBody RoleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        RoleResponse created = service.createRole(request.name(), request.description(), request.permissions(),
                actor(jwt));
        return ResponseEntity.created(URI.create("/api/v1/access/roles/" + created.id())).body(created);
    }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('role:manage')")
    public RoleResponse updateRole(@PathVariable UUID roleId, @Valid @RequestBody RoleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return service.updateRole(roleId, request.name(), request.description(), request.permissions(), actor(jwt));
    }

    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('role:manage')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRole(@PathVariable UUID roleId, @AuthenticationPrincipal Jwt jwt) {
        service.deleteRole(roleId, actor(jwt));
    }

    // ------------------------------------------------------------ accounts

    @GetMapping("/accounts/{userId}")
    @PreAuthorize("hasAnyAuthority('account:manage', 'role:assign')")
    public AccountResponse account(@PathVariable UUID userId) {
        return service.getAccount(userId);
    }

    @PostMapping("/accounts/{userId}/roles")
    @PreAuthorize("hasAuthority('role:assign')")
    @ResponseStatus(HttpStatus.CREATED)
    public AssignmentResponse assignRole(@PathVariable UUID userId, @Valid @RequestBody AssignmentRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return service.assignRole(userId, request.roleId(), request.departmentScope(), actor(jwt));
    }

    @DeleteMapping("/accounts/{userId}/roles/{assignmentId}")
    @PreAuthorize("hasAuthority('role:assign')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeRole(@PathVariable UUID userId, @PathVariable UUID assignmentId,
            @AuthenticationPrincipal Jwt jwt) {
        service.revokeAssignment(userId, assignmentId, actor(jwt));
    }

    @PostMapping("/accounts/{userId}/deactivate")
    @PreAuthorize("hasAuthority('account:manage')")
    public AccountResponse deactivate(@PathVariable UUID userId, @AuthenticationPrincipal Jwt jwt) {
        return service.deactivate(userId, actor(jwt));
    }

    @PostMapping("/accounts/{userId}/reactivate")
    @PreAuthorize("hasAuthority('account:manage')")
    public AccountResponse reactivate(@PathVariable UUID userId, @AuthenticationPrincipal Jwt jwt) {
        return service.reactivate(userId, actor(jwt));
    }

    @PostMapping("/accounts/{userId}/activation-link")
    @PreAuthorize("hasAuthority('account:manage')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendActivationLink(@PathVariable UUID userId) {
        service.resendActivationLink(userId);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
