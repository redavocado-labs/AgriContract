package com.agricontract.product.application.dto;

import java.time.Instant;

/**
 * getPlatformStats (#901): real marketplace counts for the public home page. A listing counts while a buyer can
 * reserve from it (AVAILABLE or PARTIALLY_COMMITTED, not suspended); provinces are the declared provinces of those
 * listings' plots.
 */
public record PlatformStats(long availableListings, long sellersWithListings, long provinces, Instant asOf) {
}
