package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/** The seller's view of a plot's latest UC12 review (contract PlotReviewSummary): the Operator's last note. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record PlotReviewSummary(
        String reviewId,
        PlotReviewStatus status,
        List<PlotReviewReason> reasons,
        String note,       // of the last decision; null while undecided
        Instant decidedAt  // of the last decision; null while undecided
) {
    public static PlotReviewSummary from(PlotReview review) {
        PlotReviewDecision last = review.lastDecision().orElse(null);
        return new PlotReviewSummary(review.getReviewId().value(), review.getStatus(),
                review.getReasons().stream().sorted().toList(),
                last == null ? null : last.note(), last == null ? null : last.decidedAt());
    }
}
