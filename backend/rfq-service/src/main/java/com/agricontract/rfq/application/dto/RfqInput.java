package com.agricontract.rfq.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** RfqInput as received; the domain validates the rules. */
public record RfqInput(String coffeeType, BigDecimal maxMoisturePercent, BigDecimal maxForeignMatterPercent,
                       BigDecimal maxBlackBrokenBeansPercent, BigDecimal quantityKg, String priceCeiling,
                       List<String> sourceProvinceCodes, LocalDate needByDate, Boolean requireEudrPass,
                       Instant expiresAt, String note) {
}
