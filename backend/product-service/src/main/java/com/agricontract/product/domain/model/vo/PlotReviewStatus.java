package com.agricontract.product.domain.model.vo;

// UC12 (D104): OPEN and NEEDS_EVIDENCE are open, ACCEPTED and RISK_CONFIRMED are closed.
public enum PlotReviewStatus {
    OPEN, NEEDS_EVIDENCE, ACCEPTED, RISK_CONFIRMED;

    public boolean isOpen() {
        return this == OPEN || this == NEEDS_EVIDENCE;
    }
}
