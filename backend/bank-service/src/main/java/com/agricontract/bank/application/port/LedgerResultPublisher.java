package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.LedgerCommand;
import com.agricontract.bank.domain.model.LedgerEntry;

// Writes ledger results and transfer flags to the outbox inside the caller's transaction.
public interface LedgerResultPublisher {

    void completed(LedgerCommand command, LedgerEntry entry);

    void largeTransferFlagged(LedgerCommand command, LedgerEntry transfer);

    void failed(LedgerCommand command, String reason);
}
