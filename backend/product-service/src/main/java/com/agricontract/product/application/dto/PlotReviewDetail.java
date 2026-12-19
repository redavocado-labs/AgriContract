package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * getPlotReview / decidePlotReview response, the contract's PlotReviewDetail (PlotReviewItem plus the plots and the
 * evidence: the cadastral extract in force (UC10) and the field photo check (UC11), null when there is none).
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record PlotReviewDetail(
        String reviewId,
        String registryEntryId,
        String sellerId,
        String householdLabel,
        PlotReviewStatus status,
        List<PlotReviewReason> reasons,
        BigDecimal overlapPercent,
        Instant openedAt,
        PlotGeometryView plot,
        List<OverlappingPlotView> overlappingPlots,
        GeoRiskLevel geoRiskLevel,
        VerificationLevel verificationLevel,
        String cadastralExtractFileId,
        Instant fieldPhotoVerifiedAt,
        // oldest first
        List<PlotReviewDecisionView> history,
        // every file of the plot, newest first, opened with downloadPlotReviewFile (#901)
        List<PlotFileRow> files
) {
}
