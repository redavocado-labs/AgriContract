package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.ForceMajeureCommands;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.exception.MilestoneNotFoundException;
import com.agricontract.contract.domain.repository.ConsentEvidenceRepository;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.MilestoneStatusMail;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.EvidenceAttachment;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.consent.ConsentActionType;
import com.agricontract.contract.domain.model.consent.ConsentEvidence;
import com.agricontract.contract.domain.model.consent.ConsentStatement;
import com.agricontract.contract.domain.model.consent.ConsentSubjectType;
import com.agricontract.contract.domain.model.consent.OperationalConsentStatements;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureConsent;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import com.agricontract.contract.domain.repository.MilestoneEvidenceRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * claimForceMajeure (D127, #244). The SELLER files a force majeure claim on one milestone: a BreachCase with reason
 * FORCE_MAJEURE plus what the seller states (the day they learned of the event, what they can still deliver, the
 * reason for a late claim). The milestone waits in FORCE_MAJEURE_PENDING_REVIEW; funding stays on its schedule. An
 * undecided NON_DELIVERY or FAILURE_TO_RECEIVE case whose money has not moved is held until the claim is decided.
 *
 * <p>API order: role (endpoint), party (403), milestone (404), the body (400: dates, quantity, late reason, files the
 * seller uploaded for the milestone), the key, then the state (409: contract, claim limit, milestone, consent, files
 * READY). One transaction under the contract lock, then the milestone lock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClaimForceMajeureUseCase {
    static final String OPERATION = "CLAIM_FORCE_MAJEURE";

    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final BreachCaseRepository breachCases;
    private final ForceMajeureClaimRepository claims;
    private final RemedyDecisionRepository remedyDecisions;
    private final MilestoneEvidenceRepository evidence;
    private final ConsentEvidenceRepository consents;
    private final OperationalConsentStatements statements;
    private final ContractEventPublisher events;
    private final EvidenceAttachment attachment;
    private final IdempotencyStore idempotencyStore;
    private final VietnamBusinessDays calendar;
    private final TransactionRunner transactions;
    private final Clock clock;

    public String execute(ForceMajeureCommands.Claim command) {
        Result result = transactions.inTransaction(() -> claim(command));
        attachment.confirmNow(result.named());
        return result.claimId();
    }

    private record Result(String claimId, List<String> named) {
    }

    private Result claim(ForceMajeureCommands.Claim command) {
        Contract contract = contracts.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new ContractNotFoundException(command.contractId()));
        requireSeller(contract, command.actorId());
        Milestone milestone = milestones.findByIdForUpdate(command.milestoneId())
                .filter(m -> m.contractId().equals(command.contractId()))
                .orElseThrow(() -> new MilestoneNotFoundException(command.contractId(), command.milestoneId()));
        List<String> fileIds = List.copyOf(command.evidenceFileIds());
        Map<String, MilestoneEvidenceFile> known = evidence.findByIds(fileIds);
        MilestoneEvidenceFile.requireAllUploadedBy(fileIds, command.actorId(), milestone.milestoneId(), known);
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        int window = contract.getCoffeeTerms().snapshot().negotiated().forceMajeureReportWindowDays();
        // 400 first: the claim as stated, whatever the milestone's state.
        ForceMajeureClaim.file("check", command.contractId(), milestone.milestoneId(), milestone.milestoneIndex(), 1,
                command.eventKnownOn(), command.remainingQuantityKg(), command.lateReason(),
                milestone.committedQuantity(), milestone.status(), null, window, now, calendar);
        IdempotencyStore.Outcome outcome = idempotencyStore.claim(command.actorId(), OPERATION,
                command.idempotencyKey(), requestHash(command));
        if (outcome == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        if (outcome == IdempotencyStore.Outcome.REPLAY) {
            return new Result(idempotencyStore.resultOf(command.actorId(), OPERATION, command.idempotencyKey())
                    .orElseThrow(() -> new IllegalStateException("A replayed claim has no recorded id")), List.of());
        }

        TerminationGuard.requireOperating(contract);
        if (contract.getStatus() != ContractStatus.ACTIVE) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "The contract is " + contract.getStatus() + "; force majeure is claimed while it is ACTIVE.");
        }
        List<ForceMajeureClaim> previous = claims.findByMilestoneId(milestone.milestoneId());
        if (ForceMajeureClaim.claimsLeft(previous) == 0) {
            throw new ContractConflictException(ContractConflictException.FORCE_MAJEURE_CLAIM_LIMIT,
                    previous.isEmpty() || previous.get(previous.size() - 1).decisionFinal()
                            ? "This milestone takes no more force majeure claims."
                            : "A force majeure claim on this milestone still waits for its final decision.");
        }
        String held = heldCase(milestone).orElse(null);
        MilestoneStatus before = milestone.claimForceMajeure();
        String claimId = UUID.randomUUID().toString();
        ForceMajeureClaim claim = ForceMajeureClaim.file(claimId, command.contractId(), milestone.milestoneId(),
                milestone.milestoneIndex(), previous.size() + 1, command.eventKnownOn(),
                command.remainingQuantityKg(), command.lateReason(), milestone.committedQuantity(), before, held,
                window, now, calendar);
        ConsentEvidence consent = consent(milestone, claim, fileIds, command, now);
        MilestoneEvidenceFile.requireAllReady(fileIds, known);

        consents.append(consent);
        breachCases.insert(BreachCase.claimedForceMajeure(claimId, command.contractId(), milestone.milestoneId(),
                fileIds, now));
        claims.insert(claim);
        milestones.update(milestone);
        evidence.markNamed(fileIds, now);
        events.forceMajeureClaimed(claim);
        events.milestoneStatusRequested(contract, milestone, MilestoneStatusMail.FORCE_MAJEURE, null, now);
        idempotencyStore.recordResult(command.actorId(), OPERATION, command.idempotencyKey(), claimId);
        log.info("event=force_majeure_claimed contractId={} milestoneId={} forceMajeureClaimId={} claimNumber={}"
                        + " late={} remainingKg={} previousStatus={} heldBreachCaseId={}", command.contractId(),
                milestone.milestoneId(), claimId, claim.claimNumber(), claim.late(),
                claim.remainingQuantityKg().toPlainString(), before, held);
        return new Result(claimId, fileIds);
    }

    /**
     * D127 point 5: the NON_DELIVERY or FAILURE_TO_RECEIVE case of the milestone that is still undecided (its money has
     * not moved). Other undecided cases (reputation only) are about other facts and are not held.
     */
    private Optional<String> heldCase(Milestone milestone) {
        return breachCases.findAllByMilestoneId(milestone.milestoneId()).stream()
                .filter(c -> c.breachReasonCode() == BreachReasonCode.NON_DELIVERY
                        || c.breachReasonCode() == BreachReasonCode.FAILURE_TO_RECEIVE)
                .filter(BreachCase::undecided)
                .filter(c -> remedyDecisions.findByBreachCaseId(c.breachCaseId())
                        .map(d -> d.status() != RemedyStatus.FINALIZED).orElse(true))
                .map(BreachCase::breachCaseId)
                .reduce((first, second) -> second);
    }

    private ConsentEvidence consent(Milestone milestone, ForceMajeureClaim claim, List<String> fileIds,
                                    ForceMajeureCommands.Claim command, Instant now) {
        ConsentStatement statement = statements.requireActive(ConsentActionType.CLAIM_FORCE_MAJEURE,
                command.statementVersion());
        String expected = ForceMajeureConsent.claimHash(milestone.milestoneId(), command.eventKnownOn(),
                command.remainingQuantityKg(), command.lateReason(), fileIds);
        if (!expected.equals(command.presentedContentHash())) {
            throw new ContractConflictException(ContractConflictException.CONSENT_CONTENT_MISMATCH,
                    "The claim shown does not match what was sent; review it and tick again.");
        }
        return new ConsentEvidence(UUID.randomUUID(), ConsentActionType.CLAIM_FORCE_MAJEURE,
                ConsentSubjectType.MILESTONE, milestone.milestoneId(), command.actorId(), SignerRole.SELLER,
                statement.statementCode(), statement.statementVersion(), statement.statementHash(), expected, now,
                command.idempotencyKey().toString());
    }

    /** The 403 and 404 of the claim, checked before the body is read (API order: party, milestone, body, state). */
    public void requireSellerOfMilestone(String contractId, String milestoneId, String actorId) {
        transactions.inTransaction(() -> {
            Contract contract = contracts.findById(new ContractId(contractId))
                    .orElseThrow(() -> new ContractNotFoundException(contractId));
            requireSeller(contract, actorId);
            milestones.findById(milestoneId).filter(m -> m.contractId().equals(contractId))
                    .orElseThrow(() -> new MilestoneNotFoundException(contractId, milestoneId));
        });
    }

    private static void requireSeller(Contract contract, String actorId) {
        if (contract.roleOf(actorId).filter(r -> r == SignerRole.SELLER).isEmpty()) {
            throw new UnauthorizedContractAccessException("Only the seller of this contract can claim force majeure.");
        }
    }

    private static String requestHash(ForceMajeureCommands.Claim c) {
        return CanonicalTerms.sha256(String.join("\n", c.contractId(), c.milestoneId(),
                c.eventKnownOn().toString(), c.remainingQuantityKg().stripTrailingZeros().toPlainString(),
                String.valueOf(c.lateReason()), String.join("\u0001", c.evidenceFileIds()), c.statementVersion(),
                c.presentedContentHash()));
    }
}
