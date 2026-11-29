package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.application.dto.UpdatePlotPinRequest;
import com.agricontract.product.domain.model.vo.Province;

/** updatePlot (D111/D113): the seller changes the shape or declared province of one of their plots. */
public interface UpdatePlotUseCase {

    PlotRegistryItem withPin(String sellerId, String registryEntryId, UpdatePlotPinRequest request);

    /** A KML file with exactly one placemark, named like the plot's household. */
    PlotRegistryItem withKml(String sellerId, String registryEntryId, byte[] kml, Province declaredProvince);
}
