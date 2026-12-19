package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.ContractTotals;
import com.agricontract.rfq.application.dto.RfqInput;
import com.agricontract.rfq.application.dto.RfqSummaryView;
import com.agricontract.rfq.application.dto.RfqView;
import com.agricontract.rfq.domain.model.CoffeeType;
import com.agricontract.rfq.domain.model.Rfq;
import com.agricontract.rfq.domain.model.RfqRuleViolation;
import com.agricontract.rfq.domain.model.RfqTerms;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Input → domain terms, domain → views, and the request hash an Idempotency-Key is bound to. */
public final class RfqMapping {

    private static final Pattern MONEY = Pattern.compile("^[0-9]+\\.[0-9]{2}$");

    private RfqMapping() {
    }

    static RfqTerms terms(RfqInput input) {
        CoffeeType coffeeType;
        try {
            coffeeType = CoffeeType.valueOf(String.valueOf(input.coffeeType()));
        } catch (IllegalArgumentException e) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "coffeeType must be ARABICA or ROBUSTA");
        }
        if (input.priceCeiling() == null || input.priceCeiling().length() > 11
                || !MONEY.matcher(input.priceCeiling()).matches()) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "priceCeiling must be a money string like 52000.00");
        }
        if (input.needByDate() == null) {
            throw RfqRuleViolation.invalid("VALIDATION_FAILED", "needByDate is required");
        }
        return new RfqTerms(coffeeType, input.maxMoisturePercent(), input.maxForeignMatterPercent(),
                input.maxBlackBrokenBeansPercent(), input.quantityKg(), new BigDecimal(input.priceCeiling()),
                input.sourceProvinceCodes(), input.needByDate(), Boolean.TRUE.equals(input.requireEudrPass()),
                input.note());
    }

    public static RfqView view(Rfq rfq, Integer matchCount, ContractTotals totals, boolean autoIntroductionEnabled) {
        RfqTerms t = rfq.terms();
        boolean overOffered = totals.offeredQuantityKg().add(totals.signedQuantityKg()).compareTo(t.quantityKg()) > 0;
        return new RfqView(rfq.rfqId(), rfq.buyerOrganizationId(), rfq.createdByUserId(), t.coffeeType().name(),
                t.maxMoisturePercent(), t.maxForeignMatterPercent(), t.maxBlackBrokenBeansPercent(), t.quantityKg(),
                t.priceCeiling().toPlainString(), t.sourceProvinceCodes(), t.needByDate(), t.requireEudrPass(),
                rfq.expiresAt(), t.note(), rfq.status().name(),
                rfq.closeReason() == null ? null : rfq.closeReason().name(), rfq.version(), matchCount,
                totals.offeredQuantityKg(), totals.signedQuantityKg(), overOffered, autoIntroductionEnabled,
                rfq.copiedFromRfqId(), rfq.createdAt(), rfq.publishedAt(), rfq.updatedAt(), rfq.closedAt());
    }

    public static RfqSummaryView summary(Rfq rfq) {
        RfqTerms t = rfq.terms();
        return new RfqSummaryView(rfq.rfqId(), rfq.buyerOrganizationId(), rfq.version(), t.coffeeType().name(),
                t.maxMoisturePercent(), t.maxForeignMatterPercent(), t.maxBlackBrokenBeansPercent(), t.quantityKg(),
                t.priceCeiling().toPlainString(), t.sourceProvinceCodes(), t.needByDate(), t.requireEudrPass(),
                rfq.status().name(), rfq.updatedAt() != null ? rfq.updatedAt() : rfq.createdAt());
    }

    /** SHA-256 over the parts, each length-prefixed so no two different requests share a hash. */
    static String hash(Object... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Object part : parts) {
                byte[] bytes = String.valueOf(part).getBytes(StandardCharsets.UTF_8);
                digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    static String hashInput(RfqInput input) {
        return hash(input.coffeeType(), plain(input.maxMoisturePercent()), plain(input.maxForeignMatterPercent()),
                plain(input.maxBlackBrokenBeansPercent()), plain(input.quantityKg()), input.priceCeiling(),
                input.sourceProvinceCodes(), input.needByDate(), input.requireEudrPass(), input.expiresAt(),
                input.note());
    }

    private static String plain(BigDecimal value) {
        return value == null ? "null" : value.stripTrailingZeros().toPlainString();
    }
}
