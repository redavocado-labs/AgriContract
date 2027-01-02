package com.agricontract.contract.domain.repository;

/**
 * Which page of a list to read, without Spring Data (D44). {@code sortBy} is a field name or null for the store's
 * default order.
 */
public record PageQuery(int page, int size, String sortBy, boolean descending) {
    /** {@code sortBy} for the contracts whose next delivery comes soonest first. */
    public static final String NEXT_DELIVERY = "nextDelivery";

    public PageQuery {
        if (page < 0 || size < 1) {
            throw new IllegalArgumentException("page must be >= 0 and size >= 1");
        }
    }

    public static PageQuery of(int page, int size) {
        return new PageQuery(page, size, null, false);
    }

    /** The page limits of the lists across a party's contracts (#1051), refused rather than silently changed. */
    public static PageQuery strict(int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be 0 to 10000 and size 1 to 100");
        }
        return of(page, size);
    }
}
