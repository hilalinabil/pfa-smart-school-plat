package com.pfaPrjt.services.request.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.request.entity.ProcessedEvent;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, UUID> {
}
