package com.pfaPrjt.services.notification.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.pfaPrjt.services.notification.entity.NotificationCategory;

import jakarta.validation.constraints.NotNull;

/** Request and response bodies of /api/v1/notifications (contracts/openapi/notification-service.yaml). */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationView(UUID id, NotificationCategory category, String title, String body, String link,
            Instant createdAt, Instant readAt) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    public record UnreadCount(long unread) {
    }

    public record MarkedRead(int updated) {
    }

    public record Preference(@NotNull NotificationCategory category, @NotNull Boolean enabled) {
    }

    public record Preferences(List<Preference> preferences) {
    }

    public record UpdatePreferences(@NotNull List<@NotNull @jakarta.validation.Valid Preference> preferences) {
    }
}
