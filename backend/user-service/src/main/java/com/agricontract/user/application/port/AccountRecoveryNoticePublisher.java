package com.agricontract.user.application.port;

import com.agricontract.user.application.dto.AccountRecoveryNotice;

// Writes the notice in the caller's transaction (outbox), so it is sent only if the change it reports commits.
public interface AccountRecoveryNoticePublisher {
    void publish(AccountRecoveryNotice notice);
}
