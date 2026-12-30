package com.agricontract.product.domain.model.vo;

import java.util.Collection;

/**
 * eudrStatus of a plot, and of a listing as the worst of its plots (product design §2.2.6). Declared from best to
 * worst, so the ordinal is the severity.
 */
public enum EudrStatus {
    PASS,
    PENDING,
    INCONCLUSIVE,
    NOT_PASS;

    /**
     * Layer 1 is the only layer that runs so far: LOW_RISK passes, and any other plot still waits for layer 1 or 2.
     */
    public static EudrStatus ofPlot(GeoRiskLevel layer1) {
        return layer1 == GeoRiskLevel.LOW_RISK ? PASS : PENDING;
    }

    /** A listing without plots (legacy) has nothing that passed. */
    public static EudrStatus worstOf(Collection<EudrStatus> plots) {
        return plots.stream().max(EudrStatus::compareTo).orElse(PENDING);
    }
}
