package com.pfaPrjt.services.notification.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.pfaPrjt.services.notification.entity.Notification;
import com.pfaPrjt.services.notification.entity.NotificationCategory;
import com.pfaPrjt.services.notification.entity.NotificationPreference;
import com.pfaPrjt.services.notification.repository.NotificationPreferenceRepository;
import com.pfaPrjt.services.notification.repository.NotificationRepository;

import io.micrometer.core.instrument.MeterRegistry;

/** Creates in-app notifications, unless the recipient switched the category off. */
@Service
public class InAppNotifier {

    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final MeterRegistry meters;
    private final Clock clock;

    public InAppNotifier(NotificationRepository notifications, NotificationPreferenceRepository preferences,
            MeterRegistry meters, Clock clock) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.meters = meters;
        this.clock = clock;
    }

    /** @return false if the recipient does not want this category */
    public boolean notify(UUID recipientId, NotificationCategory category, String title, String body, String link,
            UUID sourceEventId) {
        boolean enabled = preferences.findById(new NotificationPreference.Key(recipientId, category))
                .map(NotificationPreference::isEnabled).orElse(true);
        if (!enabled) {
            meters.counter("notification.in_app", "category", category.name(), "outcome", "muted").increment();
            return false;
        }
        notifications.save(new Notification(recipientId, category, title, body, link, sourceEventId,
                clock.instant()));
        meters.counter("notification.in_app", "category", category.name(), "outcome", "created").increment();
        return true;
    }
}
