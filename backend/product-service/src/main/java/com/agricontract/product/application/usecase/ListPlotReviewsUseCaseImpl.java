package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotReviewPage;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ListPlotReviewsUseCaseImpl implements ListPlotReviewsUseCase {

    private final PlotReviewRepository plotReviewRepository;
    private final PlotReviewViews views;

    @Override
    public PlotReviewPage execute(Set<PlotReviewStatus> statuses, PlotReviewReason reason, String q,
                                  PageQuery page) {
        List<PlotReview> reviews = plotReviewRepository.findByStatusOldestFirst(statuses, reason, q, page);
        long total = plotReviewRepository.countByStatus(statuses, reason, q);
        int totalPages = (int) ((total + page.size() - 1) / page.size());
        return new PlotReviewPage(views.items(reviews), page.page(), page.size(), total, totalPages);
    }
}
