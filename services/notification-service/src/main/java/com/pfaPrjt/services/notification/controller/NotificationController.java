package com.pfaPrjt.services.notification.controller;

import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.notification.dto.NotificationDtos.MarkedRead;
import com.pfaPrjt.services.notification.dto.NotificationDtos.NotificationView;
import com.pfaPrjt.services.notification.dto.NotificationDtos.PageResponse;
import com.pfaPrjt.services.notification.dto.NotificationDtos.Preferences;
import com.pfaPrjt.services.notification.dto.NotificationDtos.UnreadCount;
import com.pfaPrjt.services.notification.dto.NotificationDtos.UpdatePreferences;
import com.pfaPrjt.services.notification.service.NotificationService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * The signed-in user's own notifications. Any authenticated user may use it (no permission: it only
 * ever shows the caller's own data); the user ID is the token subject.
 */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<NotificationView> list(@RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size, @AuthenticationPrincipal Jwt jwt) {
        return service.list(user(jwt), unreadOnly, PageRequest.of(page, size));
    }

    @GetMapping("/unread-count")
    public UnreadCount unreadCount(@AuthenticationPrincipal Jwt jwt) {
        return service.unreadCount(user(jwt));
    }

    @PostMapping("/{id}/read")
    public NotificationView markRead(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.markRead(user(jwt), id);
    }

    @PostMapping("/read-all")
    public MarkedRead markAllRead(@AuthenticationPrincipal Jwt jwt) {
        return service.markAllRead(user(jwt));
    }

    @GetMapping("/preferences")
    public Preferences preferences(@AuthenticationPrincipal Jwt jwt) {
        return service.preferences(user(jwt));
    }

    @PutMapping("/preferences")
    public Preferences updatePreferences(@Valid @RequestBody UpdatePreferences body, @AuthenticationPrincipal Jwt jwt) {
        return service.updatePreferences(user(jwt), body.preferences());
    }

    private static UUID user(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
