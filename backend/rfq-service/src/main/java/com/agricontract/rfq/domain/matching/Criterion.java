package com.agricontract.rfq.domain.matching;

import java.math.BigDecimal;

/** RfqMatchCriterion (enum-ownership.md "RFQ match criterion"): weights add up to 100. */
public enum Criterion {
    QUALITY(40), PRICE(30), AVAILABILITY_DATE(15), PROVINCE(10), QUANTITY(5);

    private final BigDecimal maxPoints;

    Criterion(int maxPoints) {
        this.maxPoints = BigDecimal.valueOf(maxPoints);
    }

    public BigDecimal maxPoints() {
        return maxPoints;
    }
}
