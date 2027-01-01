package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;

public interface DownloadAccountRecoveryDocumentUseCase {
    KycDocumentFile execute(String actorId, String actorRole, String requestId, RecoveryDocumentType documentType);
}
