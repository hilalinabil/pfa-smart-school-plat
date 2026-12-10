package com.pfaPrjt.services.notification.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.notification.entity.IndexingRequest;

public interface IndexingRequestRepository extends JpaRepository<IndexingRequest, IndexingRequest.Key> {
}
