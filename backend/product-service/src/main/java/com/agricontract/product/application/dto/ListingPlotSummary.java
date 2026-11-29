package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.ListingPlot;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

/**
 * What a buyer sees of one plot behind a listing (contract ListingPlotSummary, D104), so the declared area sits next
 * to the offered quantity. Label, shape and area are the listing's own copy (design §2.4); verification, forest risk
 * and review outcome are the registry's current labels.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ListingPlotSummary(
        String registryEntryId,
        String householdLabel,
        GeometryType geometryType,
        BigDecimal areaHectares,
        VerificationLevel verificationLevel,
        GeoRiskLevel geoRiskLevel,
        boolean fieldPhotoVerified,
        ReviewOutcome reviewOutcome
) {
    public enum ReviewOutcome { UNDER_REVIEW, ACCEPTED, RISK_CONFIRMED }

    /**
     * @param live   the registry entry now; null only if it is missing, then the copy's labels are shown
     * @param review the latest review opened on the shape this listing copied (D113), null when it never had one
     */
    public static ListingPlotSummary of(ListingPlot copy, PlotRegistryEntry live, PlotReview review) {
        return new ListingPlotSummary(
                copy.sourceRegistryEntryId().value(),
                copy.householdLabel(),
                copy.geometry().type(),
                copy.geometry().areaHectares(),
                live != null ? live.getVerificationLevel() : copy.verificationLevel(),
                live != null ? live.getGeoRiskLevel() : null,
                // UC11 field photos are not stored yet (#724)
                false,
                outcomeOf(review));
    }

    private static ReviewOutcome outcomeOf(PlotReview review) {
        if (review == null) {
            return null;
        }
        return switch (review.getStatus()) {
            case OPEN, NEEDS_EVIDENCE -> ReviewOutcome.UNDER_REVIEW;
            case ACCEPTED -> ReviewOutcome.ACCEPTED;
            case RISK_CONFIRMED -> ReviewOutcome.RISK_CONFIRMED;
        };
    }
}
