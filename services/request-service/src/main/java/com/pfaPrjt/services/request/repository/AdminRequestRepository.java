package com.pfaPrjt.services.request.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import com.pfaPrjt.services.request.entity.AdminRequest;

public interface AdminRequestRepository extends JpaRepository<AdminRequest, UUID>,
        JpaSpecificationExecutor<AdminRequest> {

    @Query(value = "select nextval('request_reference_seq')", nativeQuery = true)
    long nextReferenceNumber();
}
