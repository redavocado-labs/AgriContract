package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractLockClearedCommand;
import com.agricontract.contract.application.exception.TerminalCommitRefusedException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.model.TerminalCommitResult;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.termination.ContractTermination;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ContractTerminationRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * escrow.contract_lock_cleared (D93): the contract takes its pending terminal status only when the decision it waits
 * for is among the cleared ones, with its lifecycle event in the same transaction: contract.settled for a normal
 * completion, contract.terminated (and the email to both parties) for a termination (D105). Any other outcome (not
 * ACTIVE, nothing pending, the pending decision not cleared yet) changes nothing and is acked. Unknown contract:
 * refused (DLQ). Runs inside the consumer's transaction, after its processed_event claim.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CommitTerminalAfterLockClearedUseCase {
    private final ContractRepository contracts;
    private final RemedyDecisionRepository remedyDecisions;
    private final ContractTerminationRepository terminations;
    private final ContractEventPublisher events;
    private final Clock clock;

    public void execute(ContractLockClearedCommand command) {
        Contract contract = contracts.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new TerminalCommitRefusedException("escrow.contract_lock_cleared "
                        + command.eventId() + " for unknown contract " + command.contractId()));
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        TerminalCommitResult result = contract.commitTerminal(command.remedyDecisionIds(), now);
        if (result != TerminalCommitResult.COMMITTED) {
            log.info("event=contract_lock_cleared_ignored contractId={} eventId={} result={} status={}",
                    command.contractId(), command.eventId(), result, contract.getStatus());
            return;
        }
        contracts.save(contract);
        String decisionId = contract.getPendingTerminalDecisionId();
        if (contract.getStatus() == ContractStatus.TERMINATED) {
            // A missing row is a bug of the deciding step, not of the event: throw, the message retries then DLQs.
            RemedyDecision decision = remedyDecisions.findById(decisionId).orElseThrow(() ->
                    new IllegalStateException("Contract " + command.contractId() + " waits for unknown decision "
                            + decisionId));
            ContractTermination termination = terminations.findByRemedyDecisionId(decisionId).orElseThrow(() ->
                    new IllegalStateException("Decision " + decisionId + " has no termination record"));
            events.contractTerminated(contract, termination, decision, now, command.correlationId(),
                    command.eventId());
            events.contractTerminatedNoticeRequested(contract, termination, decision, now, command.correlationId(),
                    command.eventId());
            log.info("event=contract_terminated contractId={} decisionId={} terminationType={} eventId={}",
                    command.contractId(), decisionId, termination.terminationType(), command.eventId());
            return;
        }
        events.contractSettled(contract, now, command.correlationId(), command.eventId());
        log.info("event=contract_settled contractId={} decisionId={} eventId={}", command.contractId(), decisionId,
                command.eventId());
    }
}
