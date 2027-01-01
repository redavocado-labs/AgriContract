package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;
import com.agricontract.user.domain.model.vo.SystemCloseReason;

import java.time.Instant;
import java.util.List;

// Contract AccountRecoveryRequestDetail. Restricted: only handed out after the read was audited.
public record AccountRecoveryDetailResponse(String requestId, String userId, AccountRecoveryStatus status,
                                            Instant submittedAt, Instant waitUntil, String accountEmailOrPhone,
                                            String fullName, String idNumber, String oldPhone, String newEmail,
                                            String newPhone, List<Document> documents, List<Decision> decisions,
                                            SystemCloseReason systemCloseReason) {

    // scanStatus: SCANNING, READY or REJECTED.
    public record Document(RecoveryDocumentType documentType, String scanStatus) {
    }

    // decision: APPROVE or REJECT.
    public record Decision(String decision, String reason, String decidedBy, Instant decidedAt) {
    }

    // Identity data stays out of logs.
    @Override
    public String toString() {
        return "AccountRecoveryDetailResponse[" + requestId + "]";
    }
}
