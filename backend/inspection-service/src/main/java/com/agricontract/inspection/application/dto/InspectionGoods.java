package com.agricontract.inspection.application.dto;

import java.math.BigDecimal;
import java.util.Set;

/** Signed-terms snapshot carried by inspection.level1_5_requested. */
public record InspectionGoods(String productName, int milestoneIndex, BigDecimal committedQuantityKg,
        String issueType, String warehouseLocation, QualityLimits qualityLimits) {
    public InspectionGoods {
        if (productName == null || productName.isEmpty() || milestoneIndex < 1
                || committedQuantityKg == null || committedQuantityKg.signum() <= 0 || qualityLimits == null
                || (issueType != null && !Set.of("QUANTITY", "QUALITY").contains(issueType)))
            throw new IllegalArgumentException("Invalid goods snapshot");
    }
    public record QualityLimits(String type, BigDecimal moisturePercent, BigDecimal foreignMatterPercent,
                                BigDecimal blackBrokenBeansPercent) {
        public QualityLimits {
            if (type == null || !Set.of("ARABICA", "ROBUSTA").contains(type))
                throw new IllegalArgumentException("Invalid coffee type");
            percent(moisturePercent); percent(foreignMatterPercent); percent(blackBrokenBeansPercent);
        }
        private static void percent(BigDecimal value) {
            if (value == null || value.signum() < 0 || value.compareTo(BigDecimal.valueOf(100)) > 0)
                throw new IllegalArgumentException("Invalid quality limit");
        }
    }
}
