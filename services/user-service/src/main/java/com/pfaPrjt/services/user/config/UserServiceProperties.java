package com.pfaPrjt.services.user.config;

import java.util.UUID;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings under {@code users.*} (config-repo/user-service.yml). */
@ConfigurationProperties("users")
public record UserServiceProperties(BootstrapAdmin bootstrapAdmin) {

    /**
     * First administrator, registered at startup when no user has this email yet. Without it
     * nobody could register anyone (registration requires {@code user:create}).
     *
     * @param email  leave empty to disable
     * @param roleId role requested for this user; defaults to the seeded "Administrateur" role
     */
    public record BootstrapAdmin(String email, String firstName, String lastName, UUID roleId) {

        public boolean enabled() {
            return email != null && !email.isBlank();
        }
    }
}
