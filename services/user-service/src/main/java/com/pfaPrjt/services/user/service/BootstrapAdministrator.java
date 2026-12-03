package com.pfaPrjt.services.user.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.pfaPrjt.services.user.config.UserServiceProperties;
import com.pfaPrjt.services.user.dto.UserDtos.CreateUserRequest;
import com.pfaPrjt.services.user.dto.UserDtos.InitialRoleRequest;
import com.pfaPrjt.services.user.entity.UserType;
import com.pfaPrjt.services.user.error.ApiException;
import com.pfaPrjt.services.user.repository.UserProfileRepository;

/**
 * Registers the first administrator through the normal flow (UserRegistered -> account ->
 * activation link), so that someone can sign in and register everyone else. Does nothing once
 * a user with that email exists. Safe with several replicas: the unique email lets only one win.
 */
@Component
public class BootstrapAdministrator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdministrator.class);

    private final UserServiceProperties properties;
    private final UserProfileRepository users;
    private final UserDirectoryService directory;

    public BootstrapAdministrator(UserServiceProperties properties, UserProfileRepository users,
            UserDirectoryService directory) {
        this.properties = properties;
        this.users = users;
        this.directory = directory;
    }

    @Override
    public void run(ApplicationArguments args) {
        UserServiceProperties.BootstrapAdmin admin = properties.bootstrapAdmin();
        if (admin == null || !admin.enabled() || users.existsByEmailIgnoreCase(admin.email())) {
            return;
        }
        try {
            directory.register(new CreateUserRequest(admin.email(), admin.firstName(), admin.lastName(),
                    UserType.STAFF, null, null, null, null, null,
                    List.of(new InitialRoleRequest(admin.roleId(), null))), null);
            log.info("Bootstrap administrator {} registered; the activation link follows from identity-service",
                    admin.email());
        } catch (ApiException | DataIntegrityViolationException e) {
            log.info("Bootstrap administrator already registered by another instance");
        }
    }
}
