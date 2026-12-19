package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileRow;

import java.util.List;

public interface ListMyPlotFilesUseCase {
    List<PlotFileRow> execute(String sellerId, String registryEntryId);
}
