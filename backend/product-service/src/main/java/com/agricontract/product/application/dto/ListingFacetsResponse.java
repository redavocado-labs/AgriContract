package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.ListingFacets;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** ListingSearchPage.facets (#901); minPrice and maxPrice are sent as null when nothing matches. */
public record ListingFacetsResponse(List<ValueCount> provinces, List<ValueCount> coffeeTypes, String minPrice,
                                    String maxPrice) {

    public record ValueCount(String value, long count) {
    }

    public static ListingFacetsResponse from(ListingFacets facets) {
        return new ListingFacetsResponse(
                facets.provinces().stream().map(c -> new ValueCount(c.value().name(), c.count())).toList(),
                facets.coffeeTypes().stream().map(c -> new ValueCount(c.value().name(), c.count())).toList(),
                price(facets.minPrice()), price(facets.maxPrice()));
    }

    private static String price(BigDecimal price) {
        return price == null ? null : price.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
