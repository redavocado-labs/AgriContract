package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.AccountRecoveryRequest;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;

import java.time.Instant;

// Contract AccountRecoveryRequestView: no identity data and no documents.
public record AccountRecoveryRequestResponse(String requestId, String userId, AccountRecoveryStatus status,
                                             Instant submittedAt, Instant waitUntil, String decidedBy) {
    public static AccountRecoveryRequestResponse from(AccountRecoveryRequest request) {
        return new AccountRecoveryRequestResponse(request.getRequestId(), request.getUserId(), request.getStatus(),
                request.getSubmittedAt(), request.getWaitUntil(), request.getDecidedBy());
    }
}
