package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.EudrStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Contract MatchCandidate: what rfq-service scores a listing on (product design §8d). */
public record MatchCandidate(
        String listingId,
        String listingVersionToken,
        String sellerOrganizationId,
        String productName,
        String coverImageUrl,
        CoffeeQualitySpecDto declaredQualitySpec,
        String askingUnitPrice,        // VND/kg, 2 decimals
        BigDecimal quantityAvailable,
        BigDecimal minOrderQuantity,
        LocalDate estimatedAvailabilityDate,
        List<String> plotProvinceCodes,
        EudrStatus eudrStatus
) {
    public static MatchCandidate of(Listing listing, List<String> plotProvinceCodes, EudrStatus eudrStatus) {
        return new MatchCandidate(
                listing.getListingId().value(),
                listing.getVersionToken(),
                listing.getSellerOrganization().organizationId(),
                listing.getProductName(),
                listing.getCoverImageUrl(),
                CoffeeQualitySpecDto.from(listing.getGoods().declaredQualitySpec()),
                listing.getAskingUnitPrice().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                listing.getQuantityAvailable(),
                listing.getMinOrderQuantity(),
                listing.getGoods().estimatedAvailabilityDate(),
                plotProvinceCodes,
                eudrStatus);
    }
}
