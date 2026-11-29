package com.agricontract.product.domain.service;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotOverlap;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Cross-seller overlap rule of UC12 (design §2.3c, D104, after WCF Active DRA Cocoa §5.2.5 and Fairtrade Plot
 * Insights):
 * <ul>
 *   <li>the same geometry hash as another seller's plot → DUPLICATE;</li>
 *   <li>two polygons: intersection ÷ area of the smaller plot ≥ {@code minOverlapPercent} → OVERLAP, below is GPS
 *   noise;</li>
 *   <li>two points closer than {@code minPointDistanceMeters} → OVERLAP.</li>
 * </ul>
 * A point and a polygon are not compared (the rule defines no share for them). Nothing here rejects a plot.
 */
public final class PlotOverlapDetector {

    private final BigDecimal minOverlapPercent;
    private final double minPointDistanceMeters;

    public PlotOverlapDetector(double minOverlapPercent, double minPointDistanceMeters) {
        if (minOverlapPercent <= 0 || minOverlapPercent > 100) {
            throw new IllegalArgumentException("minOverlapPercent must be in (0, 100]");
        }
        if (minPointDistanceMeters <= 0) {
            throw new IllegalArgumentException("minPointDistanceMeters must be positive");
        }
        this.minOverlapPercent = BigDecimal.valueOf(minOverlapPercent);
        this.minPointDistanceMeters = minPointDistanceMeters;
    }

    public double minPointDistanceMeters() {
        return minPointDistanceMeters;
    }

    /**
     * @param others candidate plots near {@code plot}; plots of the same seller are ignored here as well
     */
    public PlotReviewFindings detect(PlotRegistryEntry plot, Collection<PlotRegistryEntry> others) {
        Set<PlotReviewReason> reasons = EnumSet.noneOf(PlotReviewReason.class);
        List<PlotOverlap> overlaps = new ArrayList<>();
        PlotGeometry geometry = plot.getGeometry();
        for (PlotRegistryEntry other : others) {
            if (other.getSellerId().equals(plot.getSellerId())
                    || other.getRegistryEntryId().equals(plot.getRegistryEntryId())) {
                continue;
            }
            PlotGeometry otherGeometry = other.getGeometry();
            if (otherGeometry.geometryHash().equals(geometry.geometryHash())) {
                reasons.add(PlotReviewReason.DUPLICATE);
                overlaps.add(new PlotOverlap(other.getRegistryEntryId(), PlotOverlap.FULL));
            } else if (geometry.type() == GeometryType.POLYGON && otherGeometry.type() == GeometryType.POLYGON) {
                // compared as stored (2 decimals), so exactly 10% is not lost to floating-point noise
                BigDecimal percent = BigDecimal.valueOf(PlotGeometries.overlapPercent(geometry, otherGeometry))
                        .setScale(2, RoundingMode.HALF_UP);
                if (percent.compareTo(minOverlapPercent) >= 0) {
                    reasons.add(PlotReviewReason.OVERLAP);
                    overlaps.add(new PlotOverlap(other.getRegistryEntryId(), percent));
                }
            } else if (geometry.type() == GeometryType.POINT && otherGeometry.type() == GeometryType.POINT) {
                if (PlotGeometries.distanceMeters(geometry, otherGeometry) < minPointDistanceMeters) {
                    reasons.add(PlotReviewReason.OVERLAP);
                    // two pins on practically the same spot: the whole of the smaller plot is in question
                    overlaps.add(new PlotOverlap(other.getRegistryEntryId(), PlotOverlap.FULL));
                }
            }
        }
        return new PlotReviewFindings(reasons, overlaps);
    }
}
