package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;

/**
 * listMyPlots filters (#901), each optional: the household label contains {@code labelContains} (case-insensitive),
 * the geo check is at {@code geoVerificationStatus} / {@code geoRiskLevel}, and the latest review of the plot's
 * current shape (D113, the one PlotRegistryItem.review shows) is at {@code reviewStatus}; with that filter set, a plot
 * without such a review is left out.
 */
public record PlotFilter(String labelContains, GeoVerificationStatus geoVerificationStatus,
                         GeoRiskLevel geoRiskLevel, PlotReviewStatus reviewStatus) {

    public static final PlotFilter NONE = new PlotFilter(null, null, null, null);

    public PlotFilter(String labelContains, GeoVerificationStatus geoVerificationStatus, GeoRiskLevel geoRiskLevel) {
        this(labelContains, geoVerificationStatus, geoRiskLevel, null);
    }

    public PlotFilter {
        labelContains = labelContains == null || labelContains.isBlank() ? null : labelContains.strip();
    }
}
