package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileRow;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.repository.PlotFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// listMyPlotFiles (#901): every cadastral extract and field photo of the seller's plot, any scan result, newest first.
@Service
@RequiredArgsConstructor
public class ListMyPlotFilesUseCaseImpl implements ListMyPlotFilesUseCase {

    private final SellerPlots sellerPlots;
    private final PlotFileRepository plotFileRepository;

    @Override
    public List<PlotFileRow> execute(String sellerId, String registryEntryId) {
        PlotRegistryEntry plot = sellerPlots.own(sellerId, registryEntryId);
        return plotFileRepository.findByPlotNewestFirst(plot.getRegistryEntryId()).stream()
                .map(PlotFileRow::from).toList();
    }
}
