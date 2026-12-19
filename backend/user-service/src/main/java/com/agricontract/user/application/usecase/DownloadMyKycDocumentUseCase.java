package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;

public interface DownloadMyKycDocumentUseCase {
    KycDocumentFile execute(String userId, String documentId);
}
