package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.CoffeeType;

import java.math.BigDecimal;
import java.util.Set;

/**
 * The hard conditions of RFQ matching that product-service applies (product design §8d, rfq design §3.1).
 *
 * @param listingIds only these listings; null means every listing
 */
public record MatchCandidateFilter(CoffeeType coffeeType, BigDecimal quantityKg, boolean requireEudrPass,
                                   Set<String> listingIds) {
    public MatchCandidateFilter {
        listingIds = listingIds == null ? null : Set.copyOf(listingIds);
    }
}
