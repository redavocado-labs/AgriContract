package com.agricontract.rfq.domain.matching;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One MatchCandidate from product-service: a listing that already passed the hard filters product-service applies
 * (design §3.1 steps 1, 2, 3, 5). qualitySpec is null for a legacy listing without a declared spec.
 * productName and coverImageUrl are null while product-service does not send them.
 */
public record ListingCandidate(
        UUID listingId,
        String listingVersionToken,
        UUID sellerOrganizationId,
        QualitySpec qualitySpec,
        BigDecimal askingUnitPrice,
        BigDecimal quantityAvailable,
        BigDecimal minOrderQuantity,
        LocalDate estimatedAvailabilityDate,
        List<String> plotProvinceCodes,
        String eudrStatus,
        String productName,
        String coverImageUrl) {

    public ListingCandidate {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(listingVersionToken, "listingVersionToken");
        Objects.requireNonNull(sellerOrganizationId, "sellerOrganizationId");
        Objects.requireNonNull(askingUnitPrice, "askingUnitPrice");
        Objects.requireNonNull(quantityAvailable, "quantityAvailable");
        Objects.requireNonNull(minOrderQuantity, "minOrderQuantity");
        Objects.requireNonNull(eudrStatus, "eudrStatus");
        plotProvinceCodes = plotProvinceCodes == null ? List.of() : List.copyOf(plotProvinceCodes);
    }
}
