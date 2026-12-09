package com.pfaPrjt.services.assistant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Assistant Service (README §5, §7.2): the user-facing side of the AI assistant.
 *
 * <p>Owns conversations, chat messages and the sources each answer cited. For every question it
 * calls the AI Service (internal REST) with the user's own access token, so the AI Service applies
 * the user's document access rights itself. It never sees document content other than what the
 * AI Service returns for that user.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class AssistantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantServiceApplication.class, args);
    }
}
