package com.agricontract.rfq.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** RfqResponse (supplementary-services-api.yaml). matchCount is null for a DRAFT. */
public record RfqView(
        UUID rfqId,
        UUID buyerOrganizationId,
        UUID createdByUserId,
        String coffeeType,
        BigDecimal maxMoisturePercent,
        BigDecimal maxForeignMatterPercent,
        BigDecimal maxBlackBrokenBeansPercent,
        BigDecimal quantityKg,
        String priceCeiling,
        List<String> sourceProvinceCodes,
        LocalDate needByDate,
        boolean requireEudrPass,
        Instant expiresAt,
        String note,
        String status,
        String closeReason,
        int version,
        Integer matchCount,
        BigDecimal offeredQuantityKg,
        BigDecimal signedQuantityKg,
        boolean overOffered,
        boolean autoIntroductionEnabled,
        UUID copiedFromRfqId,
        Instant createdAt,
        Instant publishedAt,
        Instant updatedAt,
        Instant closedAt) {
}
