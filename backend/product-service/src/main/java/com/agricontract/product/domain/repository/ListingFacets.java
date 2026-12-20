package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.Province;

import java.math.BigDecimal;
import java.util.List;

/**
 * searchListings facets (#901): counts for the filter controls over the whole current search, before paging. A listing
 * counts once per province its plots declare. Prices are null when nothing matches.
 */
public record ListingFacets(List<Count<Province>> provinces, List<Count<CoffeeType>> coffeeTypes,
                            BigDecimal minPrice, BigDecimal maxPrice) {

    public record Count<T>(T value, long count) {
    }
}
