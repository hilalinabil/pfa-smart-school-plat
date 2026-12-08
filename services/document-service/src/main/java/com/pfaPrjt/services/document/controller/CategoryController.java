package com.pfaPrjt.services.document.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pfaPrjt.services.document.dto.CategoryDtos.CategoryResponse;
import com.pfaPrjt.services.document.dto.CategoryDtos.CreateCategoryRequest;
import com.pfaPrjt.services.document.service.CategoryService;

import jakarta.validation.Valid;

/** Categories, under the gateway route {@code /api/v1/documents/**}. */
@RestController
@RequestMapping("/api/v1/documents/categories")
public class CategoryController {

    private final CategoryService categories;

    public CategoryController(CategoryService categories) {
        this.categories = categories;
    }

    /** Reference data for browsing and upload forms. */
    @GetMapping
    @PreAuthorize("hasAnyAuthority('document:read:public', 'document:read:restricted')")
    public List<CategoryResponse> list() {
        return categories.list();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('document:update')")
    public ResponseEntity<CategoryResponse> create(@Valid @RequestBody CreateCategoryRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        CategoryResponse created = categories.create(request, UUID.fromString(jwt.getSubject()));
        return ResponseEntity.created(URI.create("/api/v1/documents/categories/" + created.code())).body(created);
    }
}
