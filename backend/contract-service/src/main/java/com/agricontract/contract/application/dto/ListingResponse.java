package com.agricontract.contract.application.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * What createOffer reads of product-service's ListingResponse (supplementary-services-api.yaml), with the contract's
 * field names (#213). The goods terms themselves come from getListingContractSnapshot, never from here. Fields the
 * offer does not use are ignored, so an additive change to the listing response does not break the read.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ListingResponse(
        String listingId,
        String sellerId,
        String productId,
        String productName,
        String unitOfMeasure,
        BigDecimal offeredQuantity,
        BigDecimal quantityAvailable,
        /** VND per unitOfMeasure, a decimal string with 2 decimals as in the contract. */
        String askingUnitPrice,
        /** DRAFT, AVAILABLE, PARTIALLY_COMMITTED, PAUSED or CLOSED. */
        String status,
        /** Opaque version the buyer must have seen; compared with the one the offer echoes (#232). */
        String listingVersionToken
) {}
