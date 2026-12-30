package com.agricontract.user.application.port;

import com.agricontract.user.domain.model.ConsentRecord;

/** consent.changed to audit-service through the outbox. Must run inside the transaction that appends the record. */
public interface ConsentChangePublisher {

    void changed(ConsentRecord record);
}
