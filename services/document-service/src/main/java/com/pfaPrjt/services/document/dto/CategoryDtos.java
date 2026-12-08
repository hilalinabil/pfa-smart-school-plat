package com.pfaPrjt.services.document.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class CategoryDtos {

    private CategoryDtos() {
    }

    public record CategoryResponse(String code, String name, String description) {
    }

    public record CreateCategoryRequest(
            @NotBlank @Pattern(regexp = "^[a-z0-9][a-z0-9_-]{0,99}$",
                    message = "lower-case letters, digits, '-' and '_' only") String code,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 1000) String description) {
    }
}
