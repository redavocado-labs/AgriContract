package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.dto.KycDocumentReadCommand;

public interface DownloadKycDocumentForReviewUseCase {
    KycDocumentFile execute(KycDocumentReadCommand command);
}
