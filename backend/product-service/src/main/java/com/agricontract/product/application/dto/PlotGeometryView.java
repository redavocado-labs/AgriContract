package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.service.PlotGeometries;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.Map;

/** One plot on the Operator's map: GeoJSON geometry in long-lat order (RFC 7946). No area for a POINT entry. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record PlotGeometryView(
        String registryEntryId,
        String sellerId,
        String householdLabel,
        GeometryType geometryType,
        Map<String, Object> geometry,
        BigDecimal areaHectares
) {
    public static PlotGeometryView from(PlotRegistryEntry entry) {
        GeometryType type = entry.getGeometry().type();
        return new PlotGeometryView(entry.getRegistryEntryId().value(), entry.getSellerId(),
                entry.getHouseholdLabel(), type, PlotGeometries.toGeoJson(entry.getGeometry()),
                type == GeometryType.POINT ? null : entry.getGeometry().areaHectares());
    }
}
