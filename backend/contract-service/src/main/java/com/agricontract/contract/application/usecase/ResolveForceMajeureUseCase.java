package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.ForceMajeureCommands;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.exception.MilestoneNotFoundException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.MilestoneStatusMail;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ForceMajeureOutcome;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.ConsentActionType;
import com.agricontract.contract.domain.model.consent.ConsentStatement;
import com.agricontract.contract.domain.model.consent.OperationalConsentStatements;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureConsent;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecisionRecord;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * resolveForceMajeure (D127, #244). An ARBITRATOR (checked at the endpoint) approves or rejects the milestone's claim
 * under review, exactly as filed, under the RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR consent (kept with the decision). A
 * first decision opens the 2-business-day contest window for the party it goes against and changes nothing else yet;
 * a contested claim is decided again by another ARBITRATOR (409 SAME_ARBITRATOR) and that decision is final at once
 * ({@link ForceMajeureOutcome}). API order: milestone (404), the body (400, at the endpoint), then the state (409:
 * no claim under review, consent). One transaction under the contract lock, then the claim's case lock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResolveForceMajeureUseCase {
    static final String OPERATION = "RESOLVE_FORCE_MAJEURE";

    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final BreachCaseRepository breachCases;
    private final ForceMajeureClaimRepository claims;
    private final OperationalConsentStatements statements;
    private final ForceMajeureOutcome outcome;
    private final ContractEventPublisher events;
    private final IdempotencyStore idempotencyStore;
    private final VietnamBusinessDays calendar;
    private final TransactionRunner transactions;
    private final Clock clock;

    public void execute(ForceMajeureCommands.Resolve command) {
        transactions.inTransaction(() -> resolve(command));
    }

    private void resolve(ForceMajeureCommands.Resolve command) {
        Contract contract = contracts.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new ContractNotFoundException(command.contractId()));
        Milestone milestone = milestones.findById(command.milestoneId())
                .filter(m -> m.contractId().equals(command.contractId()))
                .orElseThrow(() -> new MilestoneNotFoundException(command.contractId(), command.milestoneId()));
        IdempotencyStore.Outcome claimed = idempotencyStore.claim(command.actorId(), OPERATION,
                command.idempotencyKey(), requestHash(command));
        if (claimed == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        if (claimed == IdempotencyStore.Outcome.REPLAY) {
            return;
        }
        TerminationGuard.requireOperating(contract);
        List<ForceMajeureClaim> all = claims.findByMilestoneId(milestone.milestoneId());
        ForceMajeureClaim claim = all.isEmpty() ? null : all.get(all.size() - 1);
        BreachCase claimCase = claim == null ? null : breachCases.findByIdForUpdate(claim.forceMajeureClaimId())
                .orElseThrow(() -> new IllegalStateException("Claim " + claim.forceMajeureClaimId() + " has no case"));
        if (claimCase == null || claimCase.status() == BreachCaseStatus.RESOLVED) {
            throw new ContractConflictException(ContractConflictException.BREACH_CASE_ACTION_NOT_ALLOWED,
                    "No force majeure claim on this milestone waits for a decision.");
        }
        ConsentStatement statement = statements.requireActive(ConsentActionType.RESOLVE_FORCE_MAJEURE,
                command.statementVersion());
        String expected = ForceMajeureConsent.resolveHash(milestone.milestoneId(), claim.forceMajeureClaimId(),
                command.decision());
        if (!expected.equals(command.presentedContentHash())) {
            throw new ContractConflictException(ContractConflictException.CONSENT_CONTENT_MISMATCH,
                    "The decision shown does not match this claim; review it and tick again.");
        }
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        boolean contested = claimCase.contestStatus() == ContestStatus.CONTESTED;
        BreachCase decided = claimCase.decideForceMajeure(List.of("forceMajeureDecision=" + command.decision()),
                now, command.actorId(), calendar.deadline(now, BreachCase.CONTEST_WINDOW_BUSINESS_DAYS));
        ForceMajeureClaim withDecision = claim.decided(command.decision());
        breachCases.update(decided);
        claims.update(withDecision);
        claims.appendDecision(new ForceMajeureDecisionRecord(UUID.randomUUID().toString(),
                claim.forceMajeureClaimId(), claims.countDecisions(claim.forceMajeureClaimId()) + 1,
                command.decision(), command.actorId(), statement.statementCode(), statement.statementVersion(),
                statement.statementHash(), expected, now));
        if (contested) {
            outcome.makeFinal(contract, decided, withDecision, now);
        } else {
            events.milestoneStatusRequested(contract, milestone, MilestoneStatusMail.FORCE_MAJEURE,
                    decided.contestDeadline(), now);
        }
        idempotencyStore.recordResult(command.actorId(), OPERATION, command.idempotencyKey(),
                claim.forceMajeureClaimId());
        log.info("event=force_majeure_decided contractId={} milestoneId={} forceMajeureClaimId={} decision={}"
                        + " final={}", command.contractId(), milestone.milestoneId(), claim.forceMajeureClaimId(),
                command.decision(), contested);
    }

    /** The 404 of resolve, checked before the body is read. */
    public void requireMilestoneOfContract(String contractId, String milestoneId) {
        transactions.inTransaction(() -> {
            contracts.findById(new ContractId(contractId)).orElseThrow(() -> new ContractNotFoundException(contractId));
            milestones.findById(milestoneId).filter(m -> m.contractId().equals(contractId))
                    .orElseThrow(() -> new MilestoneNotFoundException(contractId, milestoneId));
        });
    }

    private static String requestHash(ForceMajeureCommands.Resolve c) {
        return CanonicalTerms.sha256(String.join("\n", c.contractId(), c.milestoneId(), c.decision().name(),
                c.statementVersion(), c.presentedContentHash()));
    }
}
