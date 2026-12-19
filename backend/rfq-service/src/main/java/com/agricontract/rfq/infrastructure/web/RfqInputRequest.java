package com.agricontract.rfq.infrastructure.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** RfqInput wire body (additionalProperties: false); the rules are checked by the domain. */
public record RfqInputRequest(String coffeeType, BigDecimal maxMoisturePercent, BigDecimal maxForeignMatterPercent,
                              BigDecimal maxBlackBrokenBeansPercent, BigDecimal quantityKg, String priceCeiling,
                              List<String> sourceProvinceCodes, LocalDate needByDate, Boolean requireEudrPass,
                              Instant expiresAt, String note) {
}
