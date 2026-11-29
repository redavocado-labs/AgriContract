package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/** One Operator decision on a review, as stored: never changed afterwards. */
public record PlotReviewDecision(PlotReviewDecisionType decision, String note, String operatorId, Instant decidedAt) {
}
