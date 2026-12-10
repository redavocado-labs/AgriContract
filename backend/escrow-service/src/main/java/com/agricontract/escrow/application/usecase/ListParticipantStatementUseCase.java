package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.port.BankLedgerReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ListParticipantStatementUseCase {

    private final BankLedgerReader ledger;

    public List<StatementLedgerEntry> execute(UUID participantId, Instant from, Instant to) {
        return ledger.entriesOfParticipant(participantId, from, to);
    }
}
