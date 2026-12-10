package com.pfaPrjt.services.notification.service;

import java.time.Clock;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.notification.dto.NotificationDtos.MarkedRead;
import com.pfaPrjt.services.notification.dto.NotificationDtos.NotificationView;
import com.pfaPrjt.services.notification.dto.NotificationDtos.PageResponse;
import com.pfaPrjt.services.notification.dto.NotificationDtos.Preference;
import com.pfaPrjt.services.notification.dto.NotificationDtos.Preferences;
import com.pfaPrjt.services.notification.dto.NotificationDtos.UnreadCount;
import com.pfaPrjt.services.notification.entity.Notification;
import com.pfaPrjt.services.notification.entity.NotificationCategory;
import com.pfaPrjt.services.notification.entity.NotificationPreference;
import com.pfaPrjt.services.notification.error.ApiException;
import com.pfaPrjt.services.notification.repository.NotificationPreferenceRepository;
import com.pfaPrjt.services.notification.repository.NotificationRepository;

/** A user's own notifications and preferences. Every lookup includes the recipient (404 otherwise). */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, NotificationPreferenceRepository preferences,
            Clock clock) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationView> list(UUID userId, boolean unreadOnly, Pageable pageable) {
        Page<Notification> page = unreadOnly
                ? notifications.findByRecipientIdAndReadAtIsNullOrderByCreatedAtDesc(userId, pageable)
                : notifications.findByRecipientIdOrderByCreatedAtDesc(userId, pageable);
        return new PageResponse<>(page.map(NotificationService::view).getContent(), page.getNumber(),
                page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public UnreadCount unreadCount(UUID userId) {
        return new UnreadCount(notifications.countByRecipientIdAndReadAtIsNull(userId));
    }

    @Transactional
    public NotificationView markRead(UUID userId, UUID id) {
        Notification n = notifications.findByIdAndRecipientId(id, userId)
                .orElseThrow(() -> ApiException.notFound("Notification not found"));
        n.markRead(clock.instant());
        return view(n);
    }

    @Transactional
    public MarkedRead markAllRead(UUID userId) {
        return new MarkedRead(notifications.markAllRead(userId, clock.instant()));
    }

    @Transactional(readOnly = true)
    public Preferences preferences(UUID userId) {
        Map<NotificationCategory, Boolean> stored = preferences.findByUserId(userId).stream()
                .collect(Collectors.toMap(NotificationPreference::getCategory, NotificationPreference::isEnabled));
        return new Preferences(Arrays.stream(NotificationCategory.values())
                .map(c -> new Preference(c, stored.getOrDefault(c, true))).toList());
    }

    @Transactional
    public Preferences updatePreferences(UUID userId, java.util.List<Preference> changes) {
        Map<NotificationCategory, NotificationPreference> stored = preferences.findByUserId(userId).stream()
                .collect(Collectors.toMap(NotificationPreference::getCategory, Function.identity()));
        for (Preference change : changes) {
            NotificationPreference existing = stored.get(change.category());
            if (existing != null) {
                existing.setEnabled(change.enabled(), clock.instant());
            } else {
                preferences.save(new NotificationPreference(userId, change.category(), change.enabled(),
                        clock.instant()));
            }
        }
        preferences.flush();
        return preferences(userId);
    }

    private static NotificationView view(Notification n) {
        return new NotificationView(n.getId(), n.getCategory(), n.getTitle(), n.getBody(), n.getLink(),
                n.getCreatedAt(), n.getReadAt());
    }
}
