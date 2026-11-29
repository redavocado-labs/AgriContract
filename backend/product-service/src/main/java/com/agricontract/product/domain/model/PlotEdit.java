package com.agricontract.product.domain.model;

/** What an edit of a plot changed (D113): it decides which checks run again. */
public enum PlotEdit {
    // nothing written, no check
    NONE,
    // only the declared province: the province cross-check runs again, geo-risk and overlap stay
    PROVINCE_ONLY,
    // a new shape: every check runs again, as for a new plot
    SHAPE
}
