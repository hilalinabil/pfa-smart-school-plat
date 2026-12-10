package com.pfaPrjt.services.identity.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Requests and responses of {@code /api/v1/auth/**}. */
public final class AuthDtos {

    /** Password rules, shared by activation and password change. */
    public static final int PASSWORD_MIN = 10;
    public static final int PASSWORD_MAX = 128;

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = PASSWORD_MAX) String password) {
    }

    public record RefreshTokenRequest(@NotBlank @Size(max = 200) String refreshToken) {
    }

    public record ActivateRequest(
            @NotBlank @Size(max = 200) String token,
            @NotBlank @Size(min = PASSWORD_MIN, max = PASSWORD_MAX) String password) {
    }

    public record ChangePasswordRequest(
            @NotBlank @Size(max = PASSWORD_MAX) String currentPassword,
            @NotBlank @Size(min = PASSWORD_MIN, max = PASSWORD_MAX) String newPassword) {
    }

    public record PasswordResetRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record PasswordResetConfirm(
            @NotBlank @Size(max = 200) String token,
            @NotBlank @Size(min = PASSWORD_MIN, max = PASSWORD_MAX) String newPassword) {
    }

    public record TokenResponse(
            String tokenType,
            String accessToken,
            long expiresIn,
            Instant accessTokenExpiresAt,
            String refreshToken,
            Instant refreshTokenExpiresAt) {
    }

    /** The caller's account as stored now (the token may be up to one access-token lifetime old). */
    public record MeResponse(
            UUID userId,
            String email,
            String status,
            List<String> roles,
            List<String> permissions,
            Map<String, List<String>> scopes) {
    }
}
