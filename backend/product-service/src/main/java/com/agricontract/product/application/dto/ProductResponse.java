package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Product;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.util.List;

/**
 * ProductResponse (supplementary-services-api.yaml). categoryName is the category's name now, null when the category is
 * unknown. archived and openListingCount are for the owner: only listMyProducts sends them, everywhere else they are
 * left out (#747).
 */
@Builder
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ProductResponse(
        String productId,
        String name,
        String unit,
        String categoryId,
        List<String> images,
        Integer cropYear,
        String harvestSeason,
        List<String> certifications,
        String categoryName,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean archived,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long openListingCount
) {
    public static ProductResponse from(Product product, String categoryName) {
        return of(product, categoryName, null, null);
    }

    public static ProductResponse forOwner(Product product, String categoryName, long openListingCount) {
        return of(product, categoryName, product.isArchived(), openListingCount);
    }

    private static ProductResponse of(Product product, String categoryName, Boolean archived, Long openListingCount) {
        return new ProductResponse(product.getProductId().value(), product.getName(), product.getUnit(),
                product.getCategoryId(), product.getImages(), product.getCropYear(), product.getHarvestSeason(),
                product.getCertifications(), categoryName, archived, openListingCount);
    }
}
