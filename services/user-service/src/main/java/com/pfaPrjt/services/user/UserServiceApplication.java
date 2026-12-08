package com.pfaPrjt.services.user;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * User Profile Service (README §5): answers "who is this person in the university?".
 *
 * <p>Owns the user directory, personal profiles and organisational attributes (department,
 * programme, staff unit). It generates the user ID when an administrator registers a user and
 * publishes UserRegistered; the Identity &amp; Access Service then creates the account.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class UserServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }
}
