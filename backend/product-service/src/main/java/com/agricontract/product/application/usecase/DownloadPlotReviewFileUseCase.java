package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileContent;

public interface DownloadPlotReviewFileUseCase {
    PlotFileContent execute(String reviewId, String fileId);
}
