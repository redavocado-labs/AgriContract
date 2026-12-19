package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotImportPreview;
import com.agricontract.product.domain.model.vo.Province;

public interface PreviewPlotImportUseCase {
    PlotImportPreview execute(String sellerId, byte[] kml, Province declaredProvince);
}
