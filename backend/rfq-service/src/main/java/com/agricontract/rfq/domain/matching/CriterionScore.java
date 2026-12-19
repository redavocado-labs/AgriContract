package com.agricontract.rfq.domain.matching;

import java.math.BigDecimal;

/** points is unrounded; detail is the human-readable reason shown in the breakdown. */
public record CriterionScore(Criterion criterion, BigDecimal points, String detail) {
}
