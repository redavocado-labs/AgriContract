package com.agricontract.product.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** renameCategory body (#901). */
public record RenameCategoryRequest(@NotBlank @Size(max = 100) String name) {
}
