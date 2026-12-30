package com.agricontract.product.application.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Contract ProductWrite, the body of updateProduct: it replaces every writable field, so an optional field left out is
 * cleared.
 */
public record UpdateProductRequest(
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 50) String unit,
        @NotBlank String categoryId,
        @NotNull @Size(min = 1, max = 5) List<@NotBlank String> imageUrls,
        @Min(2000) @Max(2100) Integer cropYear,
        @Size(max = 100) String harvestSeason,
        @Size(max = 20) List<@NotBlank @Size(max = 200) String> certifications
) {
    // additionalProperties: false in the contract
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property in product request: " + name);
    }
}
