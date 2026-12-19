package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentReadCommand;
import com.agricontract.user.application.dto.KycDocumentResponse;

import java.util.List;

public interface ListKycDocumentsForReviewUseCase {
    List<KycDocumentResponse> execute(KycDocumentReadCommand command);
}
