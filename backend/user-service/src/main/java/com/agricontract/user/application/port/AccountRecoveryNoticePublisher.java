package com.agricontract.user.application.port;

import com.agricontract.user.application.dto.AccountRecoveryNotice;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;

import java.time.Instant;

// Writes the notice in the caller's transaction (outbox), so it is sent only if the change it reports commits.
public interface AccountRecoveryNoticePublisher {
    void publish(AccountRecoveryNotice notice);

    // result: COMPLETED or REJECTED. Names no account.
    void publishResult(String requestId, String recipientEmail, AccountRecoveryStatus result, Instant occurredAt);
}
