package com.agricontract.rfq.domain.matching;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Total over the five criteria. The threshold compares the unrounded total; display rounds to one decimal. */
public record MatchScore(BigDecimal total, List<CriterionScore> criteria) {

    /** D130: 75 for the result page and for automatic introduction. */
    public static final BigDecimal THRESHOLD = BigDecimal.valueOf(75);

    public MatchScore {
        criteria = List.copyOf(criteria);
    }

    public boolean passes() {
        return total.compareTo(THRESHOLD) >= 0;
    }

    public BigDecimal displayScore() {
        return total.setScale(1, RoundingMode.HALF_UP);
    }

    /** RfqMatchItem.score: '^[0-9]{1,3}\.[0-9]+$', no trailing zeros beyond the first decimal. */
    public String exact() {
        return plain(total);
    }

    public static String plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() < 1 ? stripped.setScale(1) : stripped).toPlainString();
    }
}
