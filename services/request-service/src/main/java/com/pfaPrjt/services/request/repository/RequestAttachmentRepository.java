package com.pfaPrjt.services.request.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.request.entity.RequestAttachment;

public interface RequestAttachmentRepository extends JpaRepository<RequestAttachment, UUID> {

    List<RequestAttachment> findByRequestIdOrderByUploadedAtAsc(UUID requestId);

    Optional<RequestAttachment> findByIdAndRequestId(UUID id, UUID requestId);

    long countByRequestId(UUID requestId);
}
