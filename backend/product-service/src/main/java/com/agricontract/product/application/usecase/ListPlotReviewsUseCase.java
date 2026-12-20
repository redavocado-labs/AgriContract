package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotReviewPage;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.repository.PageQuery;

import java.util.Set;

/** listPlotReviews (UC12): the Operator's queue, oldest opened first. */
public interface ListPlotReviewsUseCase {
    default PlotReviewPage execute(Set<PlotReviewStatus> statuses, PageQuery page) {
        return execute(statuses, null, null, page);
    }

    /** reason null = any reason; q (household label or seller id contains) null = any (#901). */
    PlotReviewPage execute(Set<PlotReviewStatus> statuses, PlotReviewReason reason, String q, PageQuery page);
}
