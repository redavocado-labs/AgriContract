package com.agricontract.product.domain.model.vo;

import java.time.Instant;
import java.util.List;

/**
 * Audit record of one province cross-check applied to a plot: the exact shape (D113: its hash, and the declared area
 * of a POINT) and declared province compared, the boundary dataset version and the provinces the geometry
 * intersects. Never updated once stored.
 */
public record ProvinceCheck(RegistryEntryId registryEntryId, PlotShape shape, String datasetVersion,
                            Province declaredProvince, List<Province> matchedProvinces, boolean mismatch,
                            Instant checkedAt) {
    public ProvinceCheck {
        matchedProvinces = List.copyOf(matchedProvinces);
    }

    public String geometryHash() {
        return shape.geometryHash();
    }
}
