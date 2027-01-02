package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.AccountRecoveryStage;

import java.time.Instant;
import java.util.List;

// requestId, waitUntil and objectionLinkToken are null for a recovery by phone; the token is set on REQUESTED only.
public record AccountRecoveryNotice(String userId, String requestId, AccountRecoveryStage stage, Instant waitUntil,
                                    String objectionLinkToken, List<Recipient> recipients, Instant occurredAt) {

    public record Recipient(String userId, String email, String role) {
    }
}
