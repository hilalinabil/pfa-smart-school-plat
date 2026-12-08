package com.pfaPrjt.services.document.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.pfaPrjt.services.document.entity.Document;
import com.pfaPrjt.services.document.entity.DocumentStatus;

public interface DocumentRepository extends JpaRepository<Document, UUID>, JpaSpecificationExecutor<Document> {

    @Override
    @EntityGraph(attributePaths = "category")
    Page<Document> findAll(Specification<Document> specification, Pageable pageable);

    @EntityGraph(attributePaths = "category")
    Optional<Document> findByIdAndStatus(UUID id, DocumentStatus status);
}
