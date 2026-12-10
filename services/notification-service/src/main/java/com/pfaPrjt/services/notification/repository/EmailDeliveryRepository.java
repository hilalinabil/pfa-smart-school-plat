package com.pfaPrjt.services.notification.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.notification.entity.EmailDelivery;

public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, UUID> {
}
