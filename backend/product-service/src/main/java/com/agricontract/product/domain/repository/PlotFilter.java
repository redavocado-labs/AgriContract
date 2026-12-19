package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;

/**
 * listMyPlots filters (#901), each optional: the household label contains {@code labelContains} (case-insensitive),
 * and the geo check is at {@code geoVerificationStatus} / {@code geoRiskLevel}.
 */
public record PlotFilter(String labelContains, GeoVerificationStatus geoVerificationStatus,
                         GeoRiskLevel geoRiskLevel) {

    public static final PlotFilter NONE = new PlotFilter(null, null, null);

    public PlotFilter {
        labelContains = labelContains == null || labelContains.isBlank() ? null : labelContains.strip();
    }
}
