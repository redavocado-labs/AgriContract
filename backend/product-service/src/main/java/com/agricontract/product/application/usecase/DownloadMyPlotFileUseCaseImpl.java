package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileContent;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// downloadMyPlotFile (#901): owner only, READY files only.
@Service
@RequiredArgsConstructor
public class DownloadMyPlotFileUseCaseImpl implements DownloadMyPlotFileUseCase {

    private final SellerPlots sellerPlots;

    @Override
    public PlotFileContent execute(String sellerId, String registryEntryId, String fileId) {
        PlotRegistryEntry plot = sellerPlots.own(sellerId, registryEntryId);
        return sellerPlots.openReady(plot.getRegistryEntryId(), fileId);
    }
}
