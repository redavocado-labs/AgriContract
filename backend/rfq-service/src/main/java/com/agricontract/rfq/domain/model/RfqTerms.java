package com.agricontract.rfq.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * What the buyer asks for (rfq-service design §2): the content kept per version in rfq_version.
 * priceCeiling is VND/kg with two decimals. Delivery point and contract terms are not part of an RFQ.
 */
public record RfqTerms(
        CoffeeType coffeeType,
        BigDecimal maxMoisturePercent,
        BigDecimal maxForeignMatterPercent,
        BigDecimal maxBlackBrokenBeansPercent,
        BigDecimal quantityKg,
        BigDecimal priceCeiling,
        List<String> sourceProvinceCodes,
        LocalDate needByDate,
        boolean requireEudrPass,
        String note) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** rfq_version.quantity_kg DECIMAL(15,3). */
    private static final BigDecimal MAX_QUANTITY_KG = new BigDecimal("1000000000000");

    public RfqTerms {
        Objects.requireNonNull(coffeeType, "coffeeType");
        maxMoisturePercent = percent(maxMoisturePercent, "maxMoisturePercent");
        maxForeignMatterPercent = percent(maxForeignMatterPercent, "maxForeignMatterPercent");
        maxBlackBrokenBeansPercent = percent(maxBlackBrokenBeansPercent, "maxBlackBrokenBeansPercent");
        if (quantityKg == null || quantityKg.signum() <= 0 || quantityKg.stripTrailingZeros().scale() > 3
                || quantityKg.compareTo(MAX_QUANTITY_KG) >= 0) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "quantityKg must be greater than 0 with at most 3 decimals");
        }
        // One representation per value (rfq_version stores DECIMAL(15,3)), so a read-back equals what was written.
        quantityKg = quantityKg.stripTrailingZeros();
        if (quantityKg.scale() < 0) {
            quantityKg = quantityKg.setScale(0);
        }
        if (priceCeiling == null || priceCeiling.signum() < 0 || priceCeiling.stripTrailingZeros().scale() > 2) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "priceCeiling must be a money amount");
        }
        priceCeiling = priceCeiling.setScale(2);
        Objects.requireNonNull(needByDate, "needByDate");
        sourceProvinceCodes = sourceProvinceCodes == null ? List.of() : List.copyOf(sourceProvinceCodes);
        if (sourceProvinceCodes.size() > 34 || sourceProvinceCodes.stream().distinct().count() != sourceProvinceCodes.size()
                || sourceProvinceCodes.stream().anyMatch(code -> code == null || code.isBlank())) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "sourceProvinceCodes must be at most 34 distinct codes");
        }
        if (note != null && note.length() > 2000) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "note must be at most 2000 characters");
        }
    }

    /** RfqInput: exclusiveMinimum 0, maximum 100, multipleOf 0.01. */
    private static BigDecimal percent(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0 || value.compareTo(HUNDRED) > 0
                || value.stripTrailingZeros().scale() > 2) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", field + " must be within (0, 100] with two decimals");
        }
        return value.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }
}
