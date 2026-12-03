package com.pfaPrjt.services.user.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.user.entity.Programme;

public interface ProgrammeRepository extends JpaRepository<Programme, String> {

    List<Programme> findAllByOrderByNameAsc();
}
