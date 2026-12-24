package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.service.EvidenceAttachment;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Sends confirm-attached again for the named evidence files that are due (design §3.2.1 "Giữ file"). */
@Service
@RequiredArgsConstructor
public class RetryEvidenceAttachmentsUseCase {
    private final EvidenceAttachment attachment;

    /** Returns how many files were confirmed. */
    public int execute() {
        return attachment.retryPending();
    }
}
