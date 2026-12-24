package com.agricontract.product.domain.repository;

import java.util.List;

/** Read-only counts and texts over the listings a buyer can reserve from now (open and not suspended), #901. */
public interface MarketplaceStatsRepository {

    record Counts(long availableListings, long sellersWithListings, long provinces) {
    }

    Counts counts();

    /** Distinct product names containing {@code text} (case-insensitive), alphabetical, at most {@code limit}. */
    List<String> productNamesContaining(String text, int limit);

    /** Distinct region texts containing {@code text} (case-insensitive), alphabetical, at most {@code limit}. */
    List<String> regionsContaining(String text, int limit);

    /** Distinct seller organization names containing {@code text}, as {@link #productNamesContaining}. */
    List<String> sellerOrganizationsContaining(String text, int limit);
}
