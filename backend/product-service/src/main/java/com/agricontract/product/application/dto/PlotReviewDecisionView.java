package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;

import java.time.Instant;

public record PlotReviewDecisionView(PlotReviewDecisionType decision, String note, String operatorId,
                                     Instant decidedAt) {
    public static PlotReviewDecisionView from(PlotReviewDecision decision) {
        return new PlotReviewDecisionView(decision.decision(), decision.note(), decision.operatorId(),
                decision.decidedAt());
    }
}
