package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.GeometryType;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.Map;

/** The other seller's plot of an OVERLAP/DUPLICATE reason: PlotGeometryView plus the overlap share. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record OverlappingPlotView(
        String registryEntryId,
        String sellerId,
        String householdLabel,
        GeometryType geometryType,
        Map<String, Object> geometry,
        BigDecimal areaHectares,
        BigDecimal overlapPercent
) {
    public static OverlappingPlotView of(PlotGeometryView plot, BigDecimal overlapPercent) {
        return new OverlappingPlotView(plot.registryEntryId(), plot.sellerId(), plot.householdLabel(),
                plot.geometryType(), plot.geometry(), plot.areaHectares(), overlapPercent);
    }
}
