package com.agricontract.rfq.application.dto;

import java.time.Instant;
import java.util.UUID;

/** A row of rfq_introduction: at most one per (rfqId, sellerOrganizationId). */
public record Introduction(UUID introductionId, UUID rfqId, int rfqVersion, UUID buyerOrganizationId,
                           UUID sellerOrganizationId, UUID listingId, String score, Instant occurredAt) {
}
