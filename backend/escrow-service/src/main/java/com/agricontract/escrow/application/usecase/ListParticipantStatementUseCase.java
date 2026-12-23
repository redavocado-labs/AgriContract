package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.dto.StatementLine.Direction;
import com.agricontract.escrow.application.port.BankLedgerReader;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Statement of one participant (bank-service design §5b.2, D121): the entries paid to or locked from them, plus the
 * remedy entries that took their money to the other party. The bank books a seizure under the receiver (D86), so
 * without the second part the losing side would see its deposit locked and never leave.
 */
@Service
@RequiredArgsConstructor
public class ListParticipantStatementUseCase {

    private static final Set<String> SEIZURES =
            Set.of("DEPOSIT_FORFEITURE", "CONTRACTUAL_PENALTY", "DAMAGES_COMPENSATION");
    private static final Comparator<StatementLine> OLDEST_FIRST =
            Comparator.comparing((StatementLine line) -> line.entry().createdAt())
                    .thenComparing(line -> line.entry().entryId());

    private final BankLedgerReader ledger;
    private final EscrowContractRepository contracts;

    /** Entries with {@code from <= createdAt < to}, oldest first. */
    public List<StatementLine> execute(UUID participantId, Instant from, Instant to) {
        List<StatementLine> lines = new ArrayList<>();
        for (StatementLedgerEntry entry : ledger.entriesOfParticipant(participantId, from, to)) {
            lines.add(new StatementLine(entry, entry.entryType().startsWith("LOCK_") ? Direction.LOCKED : Direction.IN));
        }
        for (String contractId : contracts.findWithSeizurePaidToOther(participantId.toString())) {
            for (StatementLedgerEntry entry : ledger.entriesOfContract(UUID.fromString(contractId), from, to)) {
                if (SEIZURES.contains(entry.entryType()) && !participantId.equals(entry.userId())) {
                    lines.add(new StatementLine(entry, Direction.OUT));
                }
            }
        }
        lines.sort(OLDEST_FIRST);
        return lines;
    }
}
