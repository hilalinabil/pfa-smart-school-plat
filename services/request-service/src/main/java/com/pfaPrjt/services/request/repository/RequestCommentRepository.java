package com.pfaPrjt.services.request.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.request.entity.RequestComment;

public interface RequestCommentRepository extends JpaRepository<RequestComment, UUID> {

    List<RequestComment> findByRequestIdOrderByCreatedAtAsc(UUID requestId);

    List<RequestComment> findByRequestIdAndInternalFalseOrderByCreatedAtAsc(UUID requestId);
}
