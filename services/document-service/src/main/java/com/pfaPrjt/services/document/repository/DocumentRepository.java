package com.pfaPrjt.services.document.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.document.entity.Document;
import com.pfaPrjt.services.document.entity.DocumentStatus;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    @EntityGraph(attributePaths = "category")
    Optional<Document> findByIdAndStatus(UUID id, DocumentStatus status);
}
