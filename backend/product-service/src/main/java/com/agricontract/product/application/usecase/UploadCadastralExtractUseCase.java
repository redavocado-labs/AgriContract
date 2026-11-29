package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileUpload;

/** uploadCadastralExtract (UC10, D104): the plot owner attaches a cadastral map extract. */
public interface UploadCadastralExtractUseCase {
    PlotFileAccepted execute(PlotFileUpload upload);
}
