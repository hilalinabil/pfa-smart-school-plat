package com.pfaPrjt.services.request.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.request.entity.RequestType;

public interface RequestTypeRepository extends JpaRepository<RequestType, String> {

    List<RequestType> findAllByOrderBySortOrderAscLabelAsc();

    List<RequestType> findByActiveTrueOrderBySortOrderAscLabelAsc();
}
