package com.agricontract.product.application.usecase;

import org.springframework.context.annotation.Import;

/** Imports the package-private UC12 raiser for slice tests outside this package. */
@Import(PlotReviewRaiser.class)
public class PlotReviewTestBeans {
}
