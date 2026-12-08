package com.pfaPrjt.services.document.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pfaPrjt.services.document.entity.Category;

public interface CategoryRepository extends JpaRepository<Category, String> {

    boolean existsByNameIgnoreCase(String name);

    List<Category> findAllByOrderByNameAsc();
}
