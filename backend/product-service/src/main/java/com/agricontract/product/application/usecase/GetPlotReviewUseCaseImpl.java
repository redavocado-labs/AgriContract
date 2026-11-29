package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotReviewDetail;
import com.agricontract.product.common.exception.PlotReviewNotFoundException;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetPlotReviewUseCaseImpl implements GetPlotReviewUseCase {

    private final PlotReviewRepository plotReviewRepository;
    private final PlotReviewViews views;

    @Override
    public PlotReviewDetail execute(String reviewId) {
        return views.detail(plotReviewRepository.findById(new PlotReviewId(reviewId))
                .orElseThrow(() -> new PlotReviewNotFoundException(reviewId)));
    }
}
