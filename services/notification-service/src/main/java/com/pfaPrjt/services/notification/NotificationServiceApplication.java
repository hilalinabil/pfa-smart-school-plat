package com.pfaPrjt.services.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Notification Service (README §4.5, §5): turns events into messages for people.
 *
 * <ul>
 * <li>Emails asked for explicitly on {@code notification.commands} (account activation, password
 * reset), sent through SMTP.</li>
 * <li>In-app notifications derived from domain events (document indexed or failed, role assigned
 * or revoked, account activated), read through {@code /api/v1/notifications}.</li>
 * </ul>
 * It publishes no events and owns no business data of other services.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
