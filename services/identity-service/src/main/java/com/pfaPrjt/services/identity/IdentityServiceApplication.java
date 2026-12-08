package com.pfaPrjt.services.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Identity &amp; Access Service (README §5): answers "who is this and what may they do?".
 *
 * <p>Owns accounts, credentials, sign-in, token issuance and refresh, the JWKS endpoint,
 * the permission catalogue, dynamic roles and role assignments. Profile data lives in the
 * User Profile Service; both use the same user ID.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
