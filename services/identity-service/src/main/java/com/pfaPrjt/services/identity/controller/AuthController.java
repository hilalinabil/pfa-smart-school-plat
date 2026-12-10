package com.pfaPrjt.services.identity.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.identity.dto.AuthDtos.ActivateRequest;
import com.pfaPrjt.services.identity.dto.AuthDtos.ChangePasswordRequest;
import com.pfaPrjt.services.identity.dto.AuthDtos.PasswordResetConfirm;
import com.pfaPrjt.services.identity.dto.AuthDtos.PasswordResetRequest;
import com.pfaPrjt.services.identity.dto.AuthDtos.LoginRequest;
import com.pfaPrjt.services.identity.dto.AuthDtos.MeResponse;
import com.pfaPrjt.services.identity.dto.AuthDtos.RefreshTokenRequest;
import com.pfaPrjt.services.identity.dto.AuthDtos.TokenResponse;
import com.pfaPrjt.services.identity.service.ActivationService;
import com.pfaPrjt.services.identity.service.PasswordResetService;
import com.pfaPrjt.services.identity.service.AuthService;

import jakarta.validation.Valid;

/**
 * Sign-in API. Public: login, refresh, logout, activate, password reset. Authenticated: me, password.
 * No self-registration: accounts are created from UserRegistered (README §7.4).
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final ActivationService activationService;
    private final PasswordResetService passwordResetService;

    public AuthController(AuthService authService, ActivationService activationService,
            PasswordResetService passwordResetService) {
        this.authService = authService;
        this.activationService = activationService;
        this.passwordResetService = passwordResetService;
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.email(), request.password());
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request.refreshToken());
    }

    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void activate(@Valid @RequestBody ActivateRequest request) {
        activationService.activate(request.token(), request.password());
    }

    /** Always 202, whether or not the email has an account (no account enumeration). */
    @PostMapping("/password-reset/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordResetService.request(request.email());
    }

    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirm request) {
        passwordResetService.confirm(request.token(), request.newPassword());
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        return authService.me(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(UUID.fromString(jwt.getSubject()), request.currentPassword(),
                request.newPassword());
    }
}
