package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotReviewPage;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.repository.PageQuery;

import java.util.Set;

/** listPlotReviews (UC12): the Operator's queue, oldest opened first. */
public interface ListPlotReviewsUseCase {
    PlotReviewPage execute(Set<PlotReviewStatus> statuses, PageQuery page);
}
