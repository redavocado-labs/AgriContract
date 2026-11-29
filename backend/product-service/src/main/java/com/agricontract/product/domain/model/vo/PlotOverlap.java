package com.agricontract.product.domain.model.vo;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Another seller's plot that overlaps or duplicates the reviewed one: intersection area as a share of the smaller
 * plot, in percent with 2 decimals.
 */
public record PlotOverlap(RegistryEntryId otherRegistryEntryId, BigDecimal overlapPercent) {

    public static final BigDecimal FULL = new BigDecimal("100.00");

    public PlotOverlap {
        if (otherRegistryEntryId == null) throw new IllegalArgumentException("otherRegistryEntryId must not be null");
        if (overlapPercent == null || overlapPercent.signum() < 0 || overlapPercent.compareTo(FULL) > 0) {
            throw new IllegalArgumentException("overlapPercent must be between 0 and 100");
        }
        overlapPercent = overlapPercent.setScale(2, RoundingMode.HALF_UP);
    }
}
