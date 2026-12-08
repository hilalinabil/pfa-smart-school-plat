package com.pfaPrjt.services.document.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.document.entity.DocumentVersion;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, UUID> {

    Optional<DocumentVersion> findByDocumentIdAndVersionNumber(UUID documentId, int versionNumber);

    List<DocumentVersion> findByDocumentIdOrderByVersionNumberDesc(UUID documentId);

    List<DocumentVersion> findByDocumentIdIn(Collection<UUID> documentIds);
}
