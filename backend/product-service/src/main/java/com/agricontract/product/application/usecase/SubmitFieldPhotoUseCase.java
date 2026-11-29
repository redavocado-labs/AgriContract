package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotFileAccepted;
import com.agricontract.product.application.dto.PlotFileUpload;

/** submitFieldPhoto (UC11, D104): a photo taken at a HIGH_RISK or INCONCLUSIVE plot asks for a re-evaluation. */
public interface SubmitFieldPhotoUseCase {
    PlotFileAccepted execute(PlotFileUpload upload);
}
