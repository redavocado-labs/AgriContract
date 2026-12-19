package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryPage;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.PlotFilter;

public interface ListMyPlotsUseCase {
    default PlotRegistryPage execute(String sellerId, PageQuery page) {
        return execute(sellerId, PlotFilter.NONE, page);
    }

    PlotRegistryPage execute(String sellerId, PlotFilter filter, PageQuery page);
}
