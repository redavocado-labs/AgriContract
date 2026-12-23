package com.agricontract.escrow.application.port;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.domain.model.LedgerEntryView;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface BankLedgerReader {

    /**
     * Every ledger entry of the contract (bank GET /internal/v1/bank/ledger?contractId=). Throws
     * BankLedgerUnavailableException when the bank cannot answer: the caller must not dispatch without it.
     */
    List<LedgerEntryView> entriesOf(String contractId);

    /** Reads ledger entries owned by the participant within the given date-time bounds. */
    List<StatementLedgerEntry> entriesOfParticipant(UUID participantId, Instant from, Instant to);

    /** Reads every ledger entry of the contract within the given date-time bounds, whoever it is booked under. */
    List<StatementLedgerEntry> entriesOfContract(UUID contractId, Instant from, Instant to);
}
