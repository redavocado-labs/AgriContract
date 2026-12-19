package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileContent;
import com.agricontract.product.common.exception.PlotReviewNotFoundException;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// downloadPlotReviewFile (#901): an OPERATOR opens a READY file of the reviewed plot; files of other plots are 404.
@Service
@RequiredArgsConstructor
public class DownloadPlotReviewFileUseCaseImpl implements DownloadPlotReviewFileUseCase {

    private final PlotReviewRepository plotReviewRepository;
    private final SellerPlots sellerPlots;

    @Override
    public PlotFileContent execute(String reviewId, String fileId) {
        PlotReview review = plotReviewRepository.findById(new PlotReviewId(reviewId))
                .orElseThrow(() -> new PlotReviewNotFoundException(reviewId));
        return sellerPlots.openReady(review.getRegistryEntryId(), fileId);
    }
}
