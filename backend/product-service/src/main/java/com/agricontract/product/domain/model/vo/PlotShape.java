package com.agricontract.product.domain.model.vo;

import java.math.BigDecimal;

/**
 * What makes two plot geometries the same shape (D113): the geometry hash, and for a POINT also the declared area,
 * which is its D109 circle. A POLYGON's area follows from its geometry, so the hash alone decides.
 * A review decision and a forest-baseline result belong to the shape they were made on.
 *
 * @param pointAreaHectares the declared area of a POINT, without trailing zeros; null for a POLYGON
 */
public record PlotShape(String geometryHash, BigDecimal pointAreaHectares) {

    public PlotShape {
        if (geometryHash == null || geometryHash.isBlank()) {
            throw new IllegalArgumentException("geometryHash must not be blank");
        }
        // DECIMAL(10,4) reads back as 1.5000: the same area must compare equal whatever its scale
        pointAreaHectares = pointAreaHectares == null ? null : pointAreaHectares.stripTrailingZeros();
    }

    public static PlotShape of(PlotGeometry geometry) {
        return new PlotShape(geometry.geometryHash(),
                geometry.type() == GeometryType.POINT ? geometry.areaHectares() : null);
    }
}
