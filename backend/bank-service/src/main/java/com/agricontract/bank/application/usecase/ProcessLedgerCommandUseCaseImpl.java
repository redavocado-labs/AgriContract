package com.agricontract.bank.application.usecase;

import com.agricontract.bank.application.dto.LedgerCommand;
import com.agricontract.bank.application.dto.LedgerOperation;
import com.agricontract.bank.application.port.DemoFundsSwitch;
import com.agricontract.bank.application.port.LedgerResultPublisher;
import com.agricontract.bank.application.port.SystemLockStore;
import com.agricontract.bank.application.port.TransactionRunner;
import com.agricontract.bank.domain.exception.DuplicateLedgerEntryException;
import com.agricontract.bank.domain.exception.InvalidLedgerEntryException;
import com.agricontract.bank.domain.model.LedgerEntry;
import com.agricontract.bank.domain.model.Money;
import com.agricontract.bank.domain.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;

/**
 * A bank command (lock, release, refund or seize) → one ledger entry → its _completed result, or its _failed result when the
 * command breaks a ledger rule (bank design §3, §4). The bank is a "dumb writer": escrow validated conservation before
 * sending a release or refund (bank design §2b.5), so no balance is checked here; a lock fails with INSUFFICIENT_BALANCE only
 * through the D122 demo switch. sourceEventId is the idempotency key: a repeated command writes nothing and re-sends the
 * confirmation of the entry already recorded, because the repeat may mean the first confirmation was lost.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcessLedgerCommandUseCaseImpl implements ProcessLedgerCommandUseCase {

    // Circular 27/2025/TT-NHNN, Article 9: domestic electronic transfers in VND.
    private static final BigDecimal LARGE_TRANSFER_THRESHOLD = new BigDecimal("500000000.00");
    static final String INSUFFICIENT_BALANCE = "INSUFFICIENT_BALANCE";

    private final LedgerEntryRepository ledger;
    private final LedgerResultPublisher results;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final SystemLockStore locks;
    private final DemoFundsSwitch demoFunds;

    @Override
    public void execute(LedgerCommand command) {
        try {
            LedgerEntry entry = transactions.inTransaction(() -> process(command));
            if (entry != null) {
                log.info("event=bank_entry_recorded sourceEventId={} contractId={} entryType={} ledgerEntryId={}",
                        command.sourceEventId(), command.contractId(), command.entryType(), entry.getEntryId());
            }
        } catch (DuplicateLedgerEntryException e) {
            // A concurrent delivery committed first. Read its entry after rolling back the old snapshot.
            var bySource = ledger.findBySourceEventId(command.sourceEventId());
            if (bySource.isPresent()) {
                transactions.inTransaction(() -> replay(command, bySource.get()));
                return;
            }
            var byLeg = command.remedyLegId() == null ? Optional.<LedgerEntry>empty()
                    : ledger.findByRemedyLegId(command.remedyLegId());
            legAlreadyApplied(command, byLeg.orElseThrow(() -> e));
        }
    }

    private LedgerEntry process(LedgerCommand command) {
        // Acquire the shared lock before the first snapshot read. If a transition just committed,
        // the replay checks and the gate must both see its preceding ledger writes.
        locks.lockForLedger();
        var recorded = ledger.findBySourceEventId(command.sourceEventId());
        if (recorded.isPresent()) {
            replay(command, recorded.get());
            return null;
        }
        if (command.remedyLegId() != null) {
            var leg = ledger.findByRemedyLegId(command.remedyLegId());
            if (leg.isPresent()) {
                legAlreadyApplied(command, leg.get());
                return null;
            }
        }
        if (locks.isActive()) {
            results.failed(command, "SYSTEM_LOCKED");
            return null;
        }
        // D122 demo switch: the mock keeps no account balance, so "not enough money" is simulated per user. Only money
        // coming in from the buyer's/seller's own account can be short; release/refund/seize move pooled money.
        if (command.operation() == LedgerOperation.LOCK && demoFunds.isInsufficient(command.userId())) {
            log.info("event=bank_lock_insufficient_funds sourceEventId={} contractId={} userId={} entryType={}",
                    command.sourceEventId(), command.contractId(), command.userId(), command.entryType());
            results.failed(command, INSUFFICIENT_BALANCE);
            return null;
        }

        LedgerEntry entry;
        try {
            entry = LedgerEntry.create(command.sourceEventId(), command.contractId(), command.milestoneId(),
                    command.userId(), command.entryType(), command.fundType(), command.remedyDecisionId(),
                    command.remedyLegId(), new Money(command.amount()), clock.instant());
        } catch (InvalidLedgerEntryException e) {
            log.warn("event=bank_command_rejected operation={} sourceEventId={} contractId={} reason={}",
                    command.operation(), command.sourceEventId(), command.contractId(), e.getMessage());
            results.failed(command, e.getMessage());
            return null;
        }

        ledger.append(entry);
        results.completed(command, entry);
        // The mock rail executes one transfer when a new command is applied.
        if (entry.getAmount().amount().compareTo(LARGE_TRANSFER_THRESHOLD) >= 0) {
            results.largeTransferFlagged(command, entry);
        }
        return entry;
    }

    // The leg was recorded under another sourceEventId. Answering _failed would say the money did not move when it did,
    // so nothing is written or sent; escrow's pending-leg monitor alerts on the unanswered leg.
    private void legAlreadyApplied(LedgerCommand command, LedgerEntry recorded) {
        log.error("event=bank_remedy_leg_already_applied remedyLegId={} sourceEventId={} ledgerEntryId={}",
                command.remedyLegId(), command.sourceEventId(), recorded.getEntryId());
    }

    private void replay(LedgerCommand command, LedgerEntry recorded) {
        if (!sameCommand(command, recorded)) {
            // Same sourceEventId, different content: a producer bug or an edited replay. Confirming it would tell
            // escrow an amount was locked that never was, so nothing is sent.
            log.error("event=bank_command_replay_mismatch sourceEventId={} contractId={} ledgerEntryId={}",
                    command.sourceEventId(), command.contractId(), recorded.getEntryId());
            return;
        }
        log.info("event=bank_command_replayed sourceEventId={} ledgerEntryId={}",
                command.sourceEventId(), recorded.getEntryId());
        results.completed(command, recorded);
    }

    private static boolean sameCommand(LedgerCommand command, LedgerEntry recorded) {
        return command.contractId().equals(recorded.getContractId())
                && Objects.equals(command.milestoneId(), recorded.getMilestoneId())
                && command.userId().equals(recorded.getUserId())
                && command.entryType() == recorded.getEntryType()
                && command.fundType() == recorded.getFundType()
                && Objects.equals(command.remedyDecisionId(), recorded.getRemedyDecisionId())
                && Objects.equals(command.remedyLegId(), recorded.getRemedyLegId())
                && command.amount().compareTo(recorded.getAmount().amount()) == 0;
    }
}
