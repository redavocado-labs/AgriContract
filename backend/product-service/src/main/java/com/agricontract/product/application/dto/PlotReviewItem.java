package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** listPlotReviews item, exactly the contract's PlotReviewItem. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record PlotReviewItem(
        String reviewId,
        String registryEntryId,
        String sellerId,
        String householdLabel,
        PlotReviewStatus status,
        List<PlotReviewReason> reasons,
        // largest overlap with another seller's plot; null without OVERLAP/DUPLICATE
        BigDecimal overlapPercent,
        Instant openedAt
) {
}
