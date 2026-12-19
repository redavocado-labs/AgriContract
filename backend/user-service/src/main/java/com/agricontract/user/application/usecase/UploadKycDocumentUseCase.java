package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.application.dto.KycDocumentUpload;

public interface UploadKycDocumentUseCase {
    KycDocumentResponse execute(KycDocumentUpload upload);
}
