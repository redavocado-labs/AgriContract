package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.dto.ResultPage;
import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.dto.StatementLine.Direction;
import com.agricontract.escrow.application.port.BankLedgerReader;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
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
    /** Before the first ledger entry there can be. */
    private static final Instant BEGINNING = Instant.parse("2026-01-01T00:00:00Z");
    private static final Comparator<StatementLine> OLDEST_FIRST =
            Comparator.comparing((StatementLine line) -> line.entry().createdAt())
                    .thenComparing(line -> line.entry().entryId());

    private final BankLedgerReader ledger;
    private final EscrowContractRepository contracts;
    private final Clock clock;

    /** listMyEscrowEntries (#899): one page of the same lines, newest first; every filter may be null. */
    public ResultPage<StatementLine> page(UUID participantId, UUID contractId, Direction direction, Instant from,
                                          Instant to, int page, int size) {
        Instant start = from == null ? BEGINNING : from;
        Instant end = to == null ? clock.instant() : to;
        if (!start.isBefore(end)) { // Only one end was given and it lies outside the default: bank-service answers 400.
            return new ResultPage<>(List.of(), page, size, 0);
        }
        List<StatementLine> lines = execute(participantId, start, end).stream()
                .filter(line -> contractId == null || contractId.equals(line.entry().contractId()))
                .filter(line -> direction == null || direction == line.direction())
                .toList().reversed();
        long first = Math.min((long) page * size, lines.size());
        return new ResultPage<>(lines.subList((int) first, (int) Math.min(first + size, lines.size())), page, size,
                lines.size());
    }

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
