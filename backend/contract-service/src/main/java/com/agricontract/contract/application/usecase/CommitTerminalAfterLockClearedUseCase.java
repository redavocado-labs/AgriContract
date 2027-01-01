package com.agricontract.contract.application.usecase;

import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.repository.ContractMomentRepository;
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
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.domain.repository.SignatureRepository;
import com.agricontract.contract.domain.model.signature.Signature;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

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
    private final MilestoneRepository milestones;
    private final ContractEventPublisher events;
    private final ContractMomentRepository moments;
    private final SignatureRepository signatures;
    private final Clock clock;

    /**
     * D128 step 5: the old contract is SUPERSEDED, so only now the replacement (SIGNED since its second signature)
     * gets contract.signed, and escrow locks its deposits from zero. A failing lock follows the ordinary activation
     * failure path of the replacement; the supersede is never rolled back.
     */
    private void activateReplacement(Contract old, Instant now) {
        String draftId = old.getSupersededByContractId();
        Contract replacement = contracts.findByIdForUpdate(new ContractId(draftId)).orElseThrow(() ->
                new IllegalStateException("Contract " + old.getContractId().value() + " superseded by unknown "
                        + draftId));
        if (replacement.getStatus() != ContractStatus.SIGNED) {
            throw new IllegalStateException("Replacement " + draftId + " is " + replacement.getStatus()
                    + ", expected SIGNED");
        }
        // signedAt is when the second signature was made, not when the old contract cleared.
        Instant signedAt = signatures.findByContractId(draftId).stream().map(Signature::signedAt)
                .max(Instant::compareTo).orElse(now);
        events.contractSigned(replacement, signedAt);
        log.info("event=replacement_released contractId={} replacementId={}", old.getContractId().value(), draftId);
    }

    /**
     * The batches a termination returned to the buyer: decisions of their own, one per milestone it ended that was
     * funded and not weighed (TerminationCalculator). Other ended milestones have no decision, or one without money.
     */
    private List<RemedyDecision> milestoneRefunds(ContractTermination termination) {
        return termination.affectedMilestoneIds().stream()
                .flatMap(milestoneId -> remedyDecisions.findCurrentByMilestoneId(milestoneId).stream()).toList();
    }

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
        if (contract.getStatus() == ContractStatus.TERMINATED || contract.getStatus() == ContractStatus.SUPERSEDED) {
            // A missing row is a bug of the deciding step, not of the event: throw, the message retries then DLQs.
            RemedyDecision decision = remedyDecisions.findById(decisionId).orElseThrow(() ->
                    new IllegalStateException("Contract " + command.contractId() + " waits for unknown decision "
                            + decisionId));
            ContractTermination termination = terminations.findByRemedyDecisionId(decisionId).orElseThrow(() ->
                    new IllegalStateException("Decision " + decisionId + " has no termination record"));
            moments.append(ContractMoment.ended(command.contractId(),
                    contract.getStatus() == ContractStatus.SUPERSEDED ? ContractMoment.Type.SUPERSEDED
                            : ContractMoment.Type.TERMINATED, termination.requestedBy(), now));
            // Nothing changes on the milestones while the contract waits (TerminationGuard.requireOperating).
            BigDecimal undelivered = termination.undeliveredQuantity(milestones.findByContractId(command.contractId()));
            events.contractTerminated(contract, termination, decision, undelivered, now, command.correlationId(),
                    command.eventId());
            events.contractTerminatedNoticeRequested(contract, termination, decision, milestoneRefunds(termination),
                    now, command.correlationId(), command.eventId());
            log.info("event=contract_terminated contractId={} decisionId={} terminationType={}"
                            + " undeliveredKg={} eventId={}", command.contractId(), decisionId,
                    termination.terminationType(), undelivered == null ? null : undelivered.toPlainString(),
                    command.eventId());
            if (contract.getStatus() == ContractStatus.SUPERSEDED) {
                activateReplacement(contract, now);
            }
            return;
        }
        events.contractSettled(contract, now, command.correlationId(), command.eventId());
        log.info("event=contract_settled contractId={} decisionId={} eventId={}", command.contractId(), decisionId,
                command.eventId());
    }
}
