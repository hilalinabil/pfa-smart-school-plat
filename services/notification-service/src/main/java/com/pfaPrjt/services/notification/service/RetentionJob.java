package com.pfaPrjt.services.notification.service;

import java.time.Clock;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.notification.config.NotificationProperties;
import com.pfaPrjt.services.notification.repository.NotificationRepository;

/** Deletes notifications older than {@code notifications.retention.days}, nightly. */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final NotificationRepository notifications;
    private final NotificationProperties properties;
    private final Clock clock;

    public RetentionJob(NotificationRepository notifications, NotificationProperties properties, Clock clock) {
        this.notifications = notifications;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${notifications.retention.cron:0 45 3 * * *}")
    @Transactional
    public int run() {
        int deleted = notifications.deleteCreatedBefore(
                clock.instant().minus(Duration.ofDays(properties.retention().days())));
        if (deleted > 0) {
            log.info("Deleted {} notifications older than {} days", deleted, properties.retention().days());
        }
        return deleted;
    }
}
