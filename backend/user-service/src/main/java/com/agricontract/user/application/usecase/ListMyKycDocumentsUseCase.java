package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentResponse;

import java.util.List;

public interface ListMyKycDocumentsUseCase {
    List<KycDocumentResponse> execute(String userId);
}
