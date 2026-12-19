package com.agricontract.rfq.domain.matching;

import com.agricontract.rfq.domain.model.RfqTerms;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * rfq-service design §3.2, decimal only (never float). Each criterion is its weight times a fraction in [0, 1];
 * quality is 40 times the mean of three fractions, divided last so three perfect values give exactly 40.
 * Divisions keep {@link #SCALE} digits, far below anything the threshold or the one-decimal display can see.
 */
public final class MatchScorer {

    static final int SCALE = 12;
    private static final BigDecimal QUALITY_TOLERANCE = new BigDecimal("0.20");
    private static final BigDecimal PRICE_TOLERANCE = new BigDecimal("0.10");
    private static final BigDecimal LATE_DAYS_TO_ZERO = BigDecimal.valueOf(14);
    private static final BigDecimal THREE = BigDecimal.valueOf(3);

    public MatchScore score(RfqTerms rfq, ListingCandidate listing) {
        List<CriterionScore> criteria = List.of(quality(rfq, listing), price(rfq, listing), availability(rfq, listing),
                province(rfq, listing), quantity(rfq, listing));
        BigDecimal total = criteria.stream().map(CriterionScore::points).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MatchScore(total, criteria);
    }

    private static CriterionScore quality(RfqTerms rfq, ListingCandidate listing) {
        QualitySpec spec = listing.qualitySpec();
        if (spec == null) {
            return new CriterionScore(Criterion.QUALITY, BigDecimal.ZERO, "Listing chưa khai chất lượng");
        }
        Metric moisture = metric("Độ ẩm", spec.moisturePercent(), rfq.maxMoisturePercent());
        Metric foreign = metric("Tạp chất", spec.foreignMatterPercent(), rfq.maxForeignMatterPercent());
        Metric blackBroken = metric("Hạt đen vỡ", spec.blackBrokenBeansPercent(), rfq.maxBlackBrokenBeansPercent());
        BigDecimal fractions = moisture.fraction().add(foreign.fraction()).add(blackBroken.fraction());
        BigDecimal points = Criterion.QUALITY.maxPoints().multiply(fractions).divide(THREE, SCALE, RoundingMode.HALF_EVEN);
        String detail = String.join("; ", moisture.detail(), foreign.detail(), blackBroken.detail());
        return new CriterionScore(Criterion.QUALITY, normalize(points), detail);
    }

    private record Metric(BigDecimal fraction, String detail) {
    }

    private static Metric metric(String label, BigDecimal value, BigDecimal limit) {
        String shown = label + " " + MatchScore.plain(value) + "%";
        if (value.compareTo(limit) <= 0) {
            return new Metric(BigDecimal.ONE, shown + " trong mức " + MatchScore.plain(limit) + "%");
        }
        BigDecimal over = value.subtract(limit).divide(limit, SCALE, RoundingMode.HALF_EVEN);
        return new Metric(decay(over, QUALITY_TOLERANCE), shown + " vượt mức " + MatchScore.plain(limit) + "%");
    }

    private static CriterionScore price(RfqTerms rfq, ListingCandidate listing) {
        BigDecimal asking = listing.askingUnitPrice();
        BigDecimal ceiling = rfq.priceCeiling();
        if (asking.compareTo(ceiling) <= 0) {
            return new CriterionScore(Criterion.PRICE, Criterion.PRICE.maxPoints(), "Giá chào không vượt giá trần");
        }
        BigDecimal fraction = ceiling.signum() == 0 ? BigDecimal.ZERO
                : decay(asking.subtract(ceiling).divide(ceiling, SCALE, RoundingMode.HALF_EVEN), PRICE_TOLERANCE);
        return new CriterionScore(Criterion.PRICE, weighted(Criterion.PRICE, fraction), "Giá chào vượt giá trần");
    }

    private static CriterionScore availability(RfqTerms rfq, ListingCandidate listing) {
        if (listing.estimatedAvailabilityDate() == null) {
            return new CriterionScore(Criterion.AVAILABILITY_DATE, BigDecimal.ZERO, "Listing chưa khai ngày có hàng");
        }
        long late = ChronoUnit.DAYS.between(rfq.needByDate(), listing.estimatedAvailabilityDate());
        if (late <= 0) {
            return new CriterionScore(Criterion.AVAILABILITY_DATE, Criterion.AVAILABILITY_DATE.maxPoints(),
                    "Có hàng trước ngày cần");
        }
        BigDecimal fraction = BigDecimal.ONE.subtract(
                BigDecimal.valueOf(late).divide(LATE_DAYS_TO_ZERO, SCALE, RoundingMode.HALF_EVEN)).max(BigDecimal.ZERO);
        return new CriterionScore(Criterion.AVAILABILITY_DATE, weighted(Criterion.AVAILABILITY_DATE, fraction),
                "Có hàng trễ " + late + " ngày");
    }

    private static CriterionScore province(RfqTerms rfq, ListingCandidate listing) {
        boolean any = rfq.sourceProvinceCodes().isEmpty();
        if (any || listing.plotProvinceCodes().stream().anyMatch(rfq.sourceProvinceCodes()::contains)) {
            return new CriterionScore(Criterion.PROVINCE, Criterion.PROVINCE.maxPoints(),
                    any ? "Không yêu cầu tỉnh nguồn" : "Có lô ở tỉnh mong muốn");
        }
        return new CriterionScore(Criterion.PROVINCE, BigDecimal.ZERO, "Không có lô ở tỉnh mong muốn");
    }

    private static CriterionScore quantity(RfqTerms rfq, ListingCandidate listing) {
        BigDecimal fraction = listing.quantityAvailable().divide(rfq.quantityKg(), SCALE, RoundingMode.HALF_EVEN)
                .min(BigDecimal.ONE).max(BigDecimal.ZERO);
        return new CriterionScore(Criterion.QUANTITY, weighted(Criterion.QUANTITY, fraction),
                "Còn " + MatchScore.plain(listing.quantityAvailable()) + " kg");
    }

    /** max(0, 1 − over / tolerance). */
    private static BigDecimal decay(BigDecimal over, BigDecimal tolerance) {
        return BigDecimal.ONE.subtract(over.divide(tolerance, SCALE, RoundingMode.HALF_EVEN)).max(BigDecimal.ZERO);
    }

    private static BigDecimal weighted(Criterion criterion, BigDecimal fraction) {
        return normalize(criterion.maxPoints().multiply(fraction));
    }

    private static BigDecimal normalize(BigDecimal value) {
        BigDecimal scaled = value.setScale(SCALE, RoundingMode.HALF_EVEN).stripTrailingZeros();
        return scaled.scale() < 0 ? scaled.setScale(0) : scaled;
    }
}
