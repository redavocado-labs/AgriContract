package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.MyPlotDetail;

public interface GetMyPlotUseCase {
    MyPlotDetail execute(String sellerId, String registryEntryId);
}
