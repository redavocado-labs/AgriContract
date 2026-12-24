package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.BreachCaseView;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.BreachCaseCommands;
import com.agricontract.contract.application.exception.BreachCaseNotFoundException;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.exception.MilestoneNotFoundException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.MilestoneNotificationSettings;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.EvidenceAttachment;
import com.agricontract.contract.application.service.MilestoneSummaries;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.BreachRequester;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.remedy.DeliveryBreachRemedies;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.MilestoneEvidenceRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * reportBreachCase (D125, #240). A party reports a breach on one milestone. Two reports are decided at once by the
 * system (Basket A): the buyer's NON_DELIVERY once the milestone is still IN_PROGRESS after its effective delivery
 * deadline, and the seller's FAILURE_TO_RECEIVE once the milestone is still SELLER_WEIGHED after the receive window,
 * when the declaration in force carries a delivery certificate (else the case waits for the ARBITRATOR, D118). Either
 * one made early is 409 BREACH_REPORT_TOO_EARLY with the first date. LATE_DELIVERY, SIDE_SELLING (buyer against
 * seller) and WRONGFUL_REJECTION (seller against buyer) open a REPORTED case whose decision is fault and reputation
 * only. Anything else is 400. The reporter is never the breacher: the alleged role comes from the request and the
 * fault only from a decision.
 *
 * <p>API order: party (403), milestone (404), the body (400, files the caller uploaded for the milestone), the key,
 * then the state (409, files READY). One transaction under the contract lock, then the milestone lock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportBreachCaseUseCase {
    static final String OPERATION = "REPORT_BREACH_CASE";
    static final int MAX_EVIDENCE = 10;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final BreachCaseRepository breachCases;
    private final RemedyDecisionRepository remedyDecisions;
    private final MilestoneEvidenceRepository evidence;
    private final MilestoneSummaries summaries;
    private final MilestoneNotificationSettings notifications;
    private final VietnamBusinessDays calendar;
    private final ContractEventPublisher events;
    private final EvidenceAttachment attachment;
    private final IdempotencyStore idempotencyStore;
    private final TransactionRunner transactions;
    private final Clock clock;

    public BreachCaseView execute(BreachCaseCommands.Report command) {
        Result result = transactions.inTransaction(() -> report(command));
        attachment.confirmNow(result.named());
        return BreachCaseView.from(result.breachCase());
    }

    private record Result(BreachCase breachCase, List<String> named) {
    }

    private Result report(BreachCaseCommands.Report command) {
        Contract contract = contracts.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new ContractNotFoundException(command.contractId()));
        SignerRole reporter = contract.roleOf(command.actorId()).orElseThrow(() ->
                new UnauthorizedContractAccessException("This user is not a party of this contract."));
        if (command.milestoneId() == null) {
            throw new IllegalArgumentException("milestoneId is required: Phase 2 takes breach reports per milestone");
        }
        Milestone milestone = milestones.findByIdForUpdate(command.milestoneId())
                .filter(m -> m.contractId().equals(command.contractId()))
                .orElseThrow(() -> new MilestoneNotFoundException(command.contractId(), command.milestoneId()));
        requireAllowed(reporter, command.allegedBreachingRole(), command.breachReasonCode());
        List<String> fileIds = List.copyOf(command.evidenceFileIds());
        if (fileIds.size() > MAX_EVIDENCE || fileIds.stream().distinct().count() != fileIds.size()) {
            throw new IllegalArgumentException("evidenceFileIds holds at most " + MAX_EVIDENCE + " unique ids");
        }
        Map<String, MilestoneEvidenceFile> known = evidence.findByIds(fileIds);
        MilestoneEvidenceFile.requireAllUploadedBy(fileIds, command.actorId(), milestone.milestoneId(), known);
        IdempotencyStore.Outcome outcome = idempotencyStore.claim(command.actorId(), OPERATION,
                command.idempotencyKey(), requestHash(command));
        if (outcome == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        if (outcome == IdempotencyStore.Outcome.REPLAY) {
            String id = idempotencyStore.resultOf(command.actorId(), OPERATION, command.idempotencyKey())
                    .orElseThrow(() -> new IllegalStateException("A replayed breach report has no recorded case"));
            return new Result(breachCases.findById(id)
                    .orElseThrow(() -> new BreachCaseNotFoundException(command.contractId(), id)), List.of());
        }

        // 409: the contract, the milestone, then the files' scan.
        TerminationGuard.requireOperating(contract);
        if (contract.getStatus() != ContractStatus.ACTIVE) {
            throw notAllowed("The contract is " + contract.getStatus() + "; breaches are reported while it is ACTIVE.");
        }
        if (milestone.status() == MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW) {
            throw new ContractConflictException(ContractConflictException.FORCE_MAJEURE_PENDING,
                    "A force majeure claim on this milestone is under review.");
        }
        if (milestone.status() == MilestoneStatus.CREATED || milestone.status() == MilestoneStatus.CONTESTED
                || milestone.status() == MilestoneStatus.AWAITING_SELLER_RESPONSE) {
            throw notAllowed("This milestone cannot take a breach report now (" + milestone.status() + ").");
        }
        if (breachCases.findAllByMilestoneId(milestone.milestoneId()).stream().anyMatch(BreachCase::undecided)) {
            throw notAllowed("A breach case on this milestone still waits for its decision.");
        }
        MilestoneEvidenceFile.requireAllReady(fileIds, known);
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        BreachRequester requester = reporter == SignerRole.BUYER ? BreachRequester.BUYER : BreachRequester.SELLER;
        String id = UUID.randomUUID().toString();
        BreachCase opened = switch (command.breachReasonCode()) {
            case NON_DELIVERY -> nonDelivery(id, contract, milestone, command, requester, fileIds, now);
            case FAILURE_TO_RECEIVE -> failureToReceive(id, contract, milestone, command, requester, fileIds, now);
            default -> BreachCase.reportedByParty(id, command.contractId(), milestone.milestoneId(), requester,
                    command.allegedBreachingRole(), command.breachReasonCode(), command.severity(), fileIds, now);
        };
        if (opened.status() == com.agricontract.contract.domain.model.breach.BreachCaseStatus.RESOLVED) {
            // The row starts as the allegation, then takes the SYSTEM decision: the insert writes the allegation only.
            breachCases.insert(BreachCase.reportedByParty(opened.breachCaseId(), opened.contractId(),
                    opened.milestoneId(), opened.requestedBy(), opened.allegedBreachingRole(),
                    opened.breachReasonCode(), opened.severity(), opened.evidenceFileIds(), opened.reportedAt()));
            breachCases.update(opened);
        } else {
            breachCases.insert(opened);
        }
        evidence.markNamed(fileIds, now);
        events.breachReported(opened);
        events.breachNoticeRequested(contract, opened);
        if (opened.status() == com.agricontract.contract.domain.model.breach.BreachCaseStatus.RESOLVED) {
            buildSystemRemedy(contract, opened, milestone, now);
        }
        idempotencyStore.recordResult(command.actorId(), OPERATION, command.idempotencyKey(), opened.breachCaseId());
        log.info("event=breach_reported contractId={} milestoneId={} breachCaseId={} reason={} requestedBy={}"
                        + " status={} decisionSource={}", command.contractId(), milestone.milestoneId(),
                opened.breachCaseId(), opened.breachReasonCode(), requester, opened.status(), opened.decisionSource());
        return new Result(opened, fileIds);
    }

    /** The buyer's NON_DELIVERY: decided by the system once the effective delivery deadline has passed. */
    private BreachCase nonDelivery(String id, Contract contract, Milestone milestone,
                                   BreachCaseCommands.Report command, BreachRequester requester,
                                   List<String> fileIds, Instant now) {
        if (milestone.status() == MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW) {
            throw new ContractConflictException(ContractConflictException.FORCE_MAJEURE_PENDING,
                    "A force majeure claim on this milestone is under review.");
        }
        if (milestone.status() != MilestoneStatus.IN_PROGRESS) {
            throw notAllowed("NON_DELIVERY is reported on a milestone still IN_PROGRESS (" + milestone.status() + ").");
        }
        LocalDate deadline = summaries.effectiveDeliveryDeadline(milestone);
        LocalDate firstDay = deadline.plusDays(1);
        if (now.isBefore(firstDay.atStartOfDay(VietnamBusinessDays.ICT).toInstant())) {
            throw tooEarly("The delivery deadline is " + deadline.format(DATE) + "; NON_DELIVERY can be reported from "
                    + firstDay.format(DATE) + ".");
        }
        return BreachCase.decidedBySystem(id, contract.getContractId().value(), milestone.milestoneId(), requester,
                SignerRole.SELLER, BreachReasonCode.NON_DELIVERY, command.severity(), fileIds,
                List.of("effectiveDeliveryDeadline=" + deadline), now, contestDeadline(now));
    }

    /** The seller's FAILURE_TO_RECEIVE: decided by the system when a delivery certificate backs it (D118). */
    private BreachCase failureToReceive(String id, Contract contract, Milestone milestone,
                                        BreachCaseCommands.Report command, BreachRequester requester,
                                        List<String> fileIds, Instant now) {
        if (milestone.status() != MilestoneStatus.SELLER_WEIGHED || milestone.sellerWeighing() == null) {
            throw notAllowed("FAILURE_TO_RECEIVE is reported on a milestone still SELLER_WEIGHED ("
                    + milestone.status() + ").");
        }
        Instant closes = calendar.deadline(milestone.sellerWeighing().firstDeclaredAt(),
                notifications.buyerReceiveWindowDays());
        if (now.isBefore(closes)) {
            LocalDate firstDay = closes.atZone(VietnamBusinessDays.ICT).toLocalDate().plusDays(1);
            throw tooEarly("The buyer may record the receipt until " + closes.atZone(VietnamBusinessDays.ICT)
                    .toLocalDate().format(DATE) + "; FAILURE_TO_RECEIVE can be reported from " + firstDay.format(DATE)
                    + ".");
        }
        String certificate = milestone.sellerWeighing().deliveryCertificateFileId();
        if (certificate == null) {
            return BreachCase.reportedByParty(id, contract.getContractId().value(), milestone.milestoneId(),
                    requester, SignerRole.BUYER, BreachReasonCode.FAILURE_TO_RECEIVE, command.severity(), fileIds,
                    now);
        }
        List<String> evidenceFiles = new ArrayList<>(fileIds);
        if (!evidenceFiles.contains(certificate)) {
            evidenceFiles.add(certificate);
        }
        return BreachCase.decidedBySystem(id, contract.getContractId().value(), milestone.milestoneId(), requester,
                SignerRole.BUYER, BreachReasonCode.FAILURE_TO_RECEIVE, command.severity(), evidenceFiles,
                List.of("buyerReceiveWindowClosesAt=" + closes, "deliveryCertificateFileId=" + certificate), now,
                contestDeadline(now));
    }

    private void buildSystemRemedy(Contract contract, BreachCase decided, Milestone milestone, Instant now) {
        var terms = contract.getCoffeeTerms().snapshot();
        BigDecimal left = terms.sellerDepositAmount().value()
                .subtract(remedyDecisions.depositForfeited(contract.getContractId().value(),
                        RemedyFundType.SELLER_DEPOSIT).value());
        int settled = (int) milestones.findByContractId(milestone.contractId()).stream()
                .filter(m -> m.status() == MilestoneStatus.SETTLED).count();
        RemedyDecision decision = new DeliveryBreachRemedies(() -> UUID.randomUUID().toString()).decide(decided,
                milestone, terms, new VndAmount(left.signum() < 0 ? BigDecimal.ZERO : left), settled, now);
        remedyDecisions.insert(decision);
        log.info("event=remedy_decision_built remedyDecisionId={} breachCaseId={} status={} legs={}",
                decision.remedyDecisionId(), decided.breachCaseId(), decision.status(), decision.legs().size());
    }

    /** 400 for a reason or an alleged role the report does not take (D125 option C). */
    static void requireAllowed(SignerRole reporter, SignerRole alleged, BreachReasonCode reason) {
        boolean againstOther = alleged != null && alleged != reporter;
        boolean allowed = againstOther && (reporter == SignerRole.BUYER
                ? reason == BreachReasonCode.NON_DELIVERY || reason == BreachReasonCode.LATE_DELIVERY
                        || reason == BreachReasonCode.SIDE_SELLING
                : reason == BreachReasonCode.FAILURE_TO_RECEIVE || reason == BreachReasonCode.WRONGFUL_REJECTION);
        if (!allowed) {
            throw new IllegalArgumentException(reporter == SignerRole.BUYER
                    ? "The buyer reports NON_DELIVERY, LATE_DELIVERY or SIDE_SELLING against the SELLER."
                    : "The seller reports FAILURE_TO_RECEIVE or WRONGFUL_REJECTION against the BUYER.");
        }
    }

    private Instant contestDeadline(Instant now) {
        return calendar.deadline(now, BreachCase.CONTEST_WINDOW_BUSINESS_DAYS);
    }

    private static ContractConflictException tooEarly(String message) {
        return new ContractConflictException(ContractConflictException.BREACH_REPORT_TOO_EARLY, message);
    }

    private static ContractConflictException notAllowed(String message) {
        return new ContractConflictException(ContractConflictException.BREACH_CASE_ACTION_NOT_ALLOWED, message);
    }

    private static String requestHash(BreachCaseCommands.Report c) {
        return CanonicalTerms.sha256(String.join("\n", c.contractId(), c.milestoneId(),
                String.valueOf(c.allegedBreachingRole()), c.breachReasonCode().name(), c.severity().name(),
                String.join("\u0001", c.evidenceFileIds())));
    }
}
