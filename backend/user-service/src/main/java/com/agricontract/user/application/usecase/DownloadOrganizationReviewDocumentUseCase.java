package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;

public interface DownloadOrganizationReviewDocumentUseCase {
    KycDocumentFile execute(String actorId, String actorRole, String reviewId, String documentId);
}
