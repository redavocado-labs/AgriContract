package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.GeoVerificationStatus;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * listMyPlots item: what the seller needs to pick plots for a listing. No geometry (design §4). A POINT entry shows
 * the area its seller declared (D110), the area UC12 draws its circle with (D109).
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record PlotRegistryItem(
        String registryEntryId,
        String householdLabel,
        GeometryType geometryType,
        BigDecimal areaHectares,
        PlotSource source,
        Province declaredProvince,
        // D107: the coordinates touch no part of declaredProvince; false also when no boundary could answer
        boolean provinceMismatch,
        GeoVerificationStatus geoVerificationStatus,
        GeoRiskLevel geoRiskLevel,
        Instant importedAt,
        // UC12: the latest review opened on the plot's current shape (D113); null when that shape never had one
        PlotReviewSummary review
) {
    public static PlotRegistryItem from(PlotRegistryEntry entry, PlotReview review) {
        GeometryType type = entry.getGeometry().type();
        return new PlotRegistryItem(
                entry.getRegistryEntryId().value(),
                entry.getHouseholdLabel(),
                type,
                entry.getGeometry().areaHectares(),
                entry.getSource(),
                entry.getDeclaredProvince(),
                entry.isProvinceMismatch(),
                entry.getGeoVerificationStatus(),
                entry.getGeoRiskLevel(),
                entry.getImportedAt(),
                review == null ? null : PlotReviewSummary.from(review)
        );
    }
}
