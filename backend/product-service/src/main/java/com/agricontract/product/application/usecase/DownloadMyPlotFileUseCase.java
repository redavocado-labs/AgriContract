package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileContent;

public interface DownloadMyPlotFileUseCase {
    PlotFileContent execute(String sellerId, String registryEntryId, String fileId);
}
