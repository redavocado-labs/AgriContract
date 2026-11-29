package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileScan;

/** file.ready / file.failed for a plot file (UC10): applies the scan result to the plot. */
public interface RecordPlotFileScanUseCase {
    void execute(PlotFileScan scan);
}
