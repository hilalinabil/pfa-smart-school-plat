package com.pfaPrjt.services.document.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pfaPrjt.services.document.dto.CategoryDtos.CategoryResponse;
import com.pfaPrjt.services.document.dto.CategoryDtos.CreateCategoryRequest;
import com.pfaPrjt.services.document.entity.Category;
import com.pfaPrjt.services.document.error.ApiException;
import com.pfaPrjt.services.document.repository.CategoryRepository;

/** Document categories: seeded by a migration, extended by staff through the API. */
@Service
public class CategoryService {

    private static final Logger log = LoggerFactory.getLogger(CategoryService.class);

    private final CategoryRepository categories;
    private final Clock clock;

    public CategoryService(CategoryRepository categories, Clock clock) {
        this.categories = categories;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categories.findAllByOrderByNameAsc().stream().map(CategoryService::toResponse).toList();
    }

    @Transactional
    public CategoryResponse create(CreateCategoryRequest request, UUID actor) {
        String name = request.name().trim();
        if (categories.existsById(request.code()) || categories.existsByNameIgnoreCase(name)) {
            throw ApiException.conflict("A category with this code or name already exists.");
        }
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().trim();
        Category created = categories.save(new Category(request.code(), name, description, actor, clock.instant()));
        log.info("Category {} created by {}", created.getCode(), actor);
        return toResponse(created);
    }

    /** The category, or 400 if it does not exist (used when a document refers to it). */
    @Transactional(readOnly = true)
    public Category require(String code) {
        return categories.findById(code)
                .orElseThrow(() -> ApiException.badRequest("Unknown category: " + code));
    }

    static CategoryResponse toResponse(Category category) {
        return new CategoryResponse(category.getCode(), category.getName(), category.getDescription());
    }
}
