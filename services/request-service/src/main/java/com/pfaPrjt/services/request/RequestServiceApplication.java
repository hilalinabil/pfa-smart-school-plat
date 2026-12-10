package com.pfaPrjt.services.request;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Request Service (README §4.4, §7.3): administrative requests from submission to closure:
 * request types, assignment to staff, status workflow, comments, attachments and history.
 * Publishes {@code request.events}; keeps a local user directory from {@code user.events} and
 * {@code identity.events}.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class RequestServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RequestServiceApplication.class, args);
    }
}
