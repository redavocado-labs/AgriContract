package com.agricontract.rfq.application.dto;

import java.util.UUID;

/** listing.changed (thin event): which listing, its coffee type. */
public record ListingChanged(UUID eventId, UUID listingId, String coffeeType, String correlationId) {
}
