package com.agricontract.rfq.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** RfqSummary for getRfqSummaryInternal; buyerOrganizationId is sent so conversation-service checks the owner (D150). */
public record RfqSummaryView(UUID rfqId, UUID buyerOrganizationId, int version, String coffeeType,
                             BigDecimal maxMoisturePercent, BigDecimal maxForeignMatterPercent,
                             BigDecimal maxBlackBrokenBeansPercent, BigDecimal quantityKg, String priceCeiling,
                             List<String> sourceProvinceCodes, LocalDate needByDate, boolean requireEudrPass,
                             String status, Instant updatedAt) {
}
