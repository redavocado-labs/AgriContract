package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.model.vo.ListingGoods;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Contract ListingResponse (CoffeeListingResponse); no other field may appear (unevaluatedProperties: false). */
@Builder(toBuilder = true)
public record ListingResponse(
        String listingId,
        String sellerId,
        String sellerOrganizationId,   // D132, copied at create; null on a legacy row
        String sellerOrgName,          // copied at create; null on a legacy row
        String productId,
        String productName,    // snapshot field
        String unitOfMeasure,  // always KG
        BigDecimal offeredQuantity,
        BigDecimal quantityAvailable,  // server-owned, null for legacy listings
        BigDecimal minOrderQuantity,
        String askingUnitPrice,        // VND/kg, 2 decimals
        ListingStatus status,
        String listingVersionToken,    // opaque; contract-service echoes it to reserve
        List<String> registryEntryIds, // registry plots the goods come from; empty for legacy listings
        // coffee goods (contract ListingResponse); null on legacy listings. The buyer sees here what a contract
        // will freeze into its goods snapshot (design §8c).
        String categoryId,
        Commodity commodity,
        String regionText,
        CoffeeQualitySpecDto declaredQualitySpec,
        boolean legacyQualitySpecMissing,
        Integer cropYear,                // read-only, from the product
        String harvestSeason,            // read-only, from the product
        List<String> certifications,     // read-only, from the product; seller commitments, not verified
        String packagingDeclaration,
        String warehouseLocation,
        LocalDate estimatedAvailabilityDate,
        String traceabilityEvidencePackageId,
        // D104: what the buyer sees of each plot; ordered by householdLabel, empty for legacy listings
        List<ListingPlotSummary> plots,
        // open reservations; only the owner's listSellerListings sends it (#901), left out everywhere else
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer reservedOffers,
        // saved by the signed-in BUYER (#901); left out for anyone else
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean saved,
        // D158: the owner and OPERATOR only; left out for anyone else
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean suspended,
        @JsonInclude(JsonInclude.Include.NON_NULL) String suspendedReason,
        // #901: when the listing was created (UTC)
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant createdAt,
        // #901: the product's current images, cover first; left out when the product cannot be read
        @JsonInclude(JsonInclude.Include.NON_NULL) List<String> imageUrls
) {

    /** suspended and suspendedReason, for the owner or an OPERATOR (D158). */
    public ListingResponse withSuspension(Listing listing) {
        return toBuilder()
                .suspended(listing.isSuspended())
                .suspendedReason(listing.isSuspended() ? listing.getSuspension().reason() : null)
                .build();
    }
    /** {@code plots} come from ListingViews, which reads the registry's current labels for them. */
    public static ListingResponse from(Listing listing, List<ListingPlotSummary> plots) {
        ListingGoods goods = listing.getGoods();
        return ListingResponse.builder()
                .listingId(listing.getListingId().value())
                .sellerId(listing.getSellerId())
                .sellerOrganizationId(listing.getSellerOrganization() == null ? null
                        : listing.getSellerOrganization().organizationId())
                .sellerOrgName(listing.getSellerOrganization() == null ? null : listing.getSellerOrganization().name())
                .productId(listing.getProductId().value())
                .productName(listing.getProductName())
                .unitOfMeasure(Listing.UNIT_OF_MEASURE)
                .offeredQuantity(listing.getOfferedQuantity())
                .quantityAvailable(listing.getQuantityAvailable())
                .minOrderQuantity(listing.getMinOrderQuantity())
                .askingUnitPrice(listing.getAskingUnitPrice().setScale(2, RoundingMode.UNNECESSARY).toPlainString())
                .status(listing.getStatus())
                .listingVersionToken(listing.getVersionToken())
                .registryEntryIds(listing.getPlots().stream().map(p -> p.sourceRegistryEntryId().value()).toList())
                .categoryId(goods.categoryId() == null ? null : goods.categoryId().value())
                .commodity(goods.commodity())
                .regionText(goods.regionText())
                .declaredQualitySpec(CoffeeQualitySpecDto.from(goods.declaredQualitySpec()))
                .legacyQualitySpecMissing(listing.isLegacyQualitySpecMissing())
                .cropYear(goods.cropYear())
                .harvestSeason(goods.harvestSeason())
                .certifications(goods.certifications())
                .packagingDeclaration(goods.packagingDeclaration())
                .warehouseLocation(goods.warehouseLocation())
                .estimatedAvailabilityDate(goods.estimatedAvailabilityDate())
                .traceabilityEvidencePackageId(goods.traceabilityEvidencePackageId())
                .plots(List.copyOf(plots))
                .createdAt(listing.getCreatedAt())
                .build();
    }
}
