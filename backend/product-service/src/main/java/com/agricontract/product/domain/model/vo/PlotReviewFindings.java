package com.agricontract.product.domain.model.vo;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** What one check found on a plot: the reasons to review it and, for OVERLAP/DUPLICATE, the other plots. */
public record PlotReviewFindings(Set<PlotReviewReason> reasons, List<PlotOverlap> overlaps) {

    public PlotReviewFindings {
        reasons = reasons.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(reasons));
        overlaps = List.copyOf(overlaps);
    }

    public static PlotReviewFindings forestRisk() {
        return new PlotReviewFindings(EnumSet.of(PlotReviewReason.FOREST_RISK), List.of());
    }

    public boolean isEmpty() {
        return reasons.isEmpty();
    }
}
