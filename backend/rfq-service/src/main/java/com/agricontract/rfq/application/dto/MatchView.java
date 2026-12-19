package com.agricontract.rfq.application.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * RfqMatchItem. sellerOrganizationName has no source yet and is left out; productName is left out while
 * MatchCandidate does not carry it.
 */
public record MatchView(UUID listingId, String listingVersionToken, UUID sellerOrganizationId,
                        @JsonInclude(JsonInclude.Include.NON_NULL) String sellerOrganizationName,
                        Listing listing, Reputation sellerReputation, String score,
                        BigDecimal displayScore, List<Criterion> criteria, int rfqVersion,
                        boolean introducedAutomatically, UUID conversationId) {

    public record Listing(@JsonInclude(JsonInclude.Include.NON_NULL) String productName, String coffeeType,
                          String coverImageUrl, String askingUnitPrice,
                          BigDecimal quantityAvailable, BigDecimal minOrderQuantity,
                          LocalDate estimatedAvailabilityDate, List<String> plotProvinceCodes, String eudrStatus) {
    }

    public record Reputation(Integer score, boolean locked) {
    }

    public record Criterion(String criterion, BigDecimal maxPoints, BigDecimal points, String detail) {
    }
}
