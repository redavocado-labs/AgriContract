package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.AddPlotRequest;
import com.agricontract.product.application.dto.PlotResponse;

public interface AddPlotManuallyUseCase {
    PlotResponse execute(String sellerId, String idempotencyKey, AddPlotRequest request);
}
