package com.agricontract.product.domain.service;

import com.agricontract.product.domain.model.PlotRegistryEntry;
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
 *   <li>otherwise intersection ÷ area of the smaller plot ≥ {@code minOverlapPercent} → OVERLAP, below is GPS
 *   noise. A POINT plot is a circle of its declared area (D109, after Satelligence / Fairtrade Plot Insights), so
 *   points and polygons are compared the same way, in any combination.</li>
 * </ul>
 * Nothing here rejects a plot.
 */
public final class PlotOverlapDetector {

    private final BigDecimal minOverlapPercent;
    public PlotOverlapDetector(double minOverlapPercent) {
        if (minOverlapPercent <= 0 || minOverlapPercent > 100) {
            throw new IllegalArgumentException("minOverlapPercent must be in (0, 100]");
        }
        this.minOverlapPercent = BigDecimal.valueOf(minOverlapPercent);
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
            } else {
                // compared as stored (2 decimals), so exactly 10% is not lost to floating-point noise
                BigDecimal percent = BigDecimal.valueOf(PlotGeometries.overlapPercent(geometry, otherGeometry))
                        .setScale(2, RoundingMode.HALF_UP);
                if (percent.compareTo(minOverlapPercent) >= 0) {
                    reasons.add(PlotReviewReason.OVERLAP);
                    overlaps.add(new PlotOverlap(other.getRegistryEntryId(), percent));
                }
            }
        }
        return new PlotReviewFindings(reasons, overlaps);
    }
}
