package com.pfaPrjt.services.identity.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.identity.entity.Credential;

public interface CredentialRepository extends JpaRepository<Credential, UUID> {
}
