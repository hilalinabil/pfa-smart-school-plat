package com.pfaPrjt.services.audit;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Audit Service (README §5, §8): records the domain events of every service in an append-only log
 * and lets authorized users search it ({@code audit:read:all}, or {@code audit:read:department}
 * limited to the departments of their role assignments).
 */
@SpringBootApplication
public class AuditServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuditServiceApplication.class, args);
    }
}
