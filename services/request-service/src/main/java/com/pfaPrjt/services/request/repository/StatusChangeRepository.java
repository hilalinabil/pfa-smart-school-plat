package com.pfaPrjt.services.request.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.request.entity.StatusChange;

public interface StatusChangeRepository extends JpaRepository<StatusChange, UUID> {

    List<StatusChange> findByRequestIdOrderByChangedAtAsc(UUID requestId);
}
