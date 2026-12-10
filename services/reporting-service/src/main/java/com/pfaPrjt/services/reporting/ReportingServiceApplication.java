package com.pfaPrjt.services.reporting;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Reporting Service (README §4.6, §5): builds statistics read models from the domain events of
 * every service, so dashboards never query another service's database. Read access:
 * {@code report:read:all}, or {@code report:read:department} limited to the departments of the
 * caller's role assignments.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ReportingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportingServiceApplication.class, args);
    }
}
