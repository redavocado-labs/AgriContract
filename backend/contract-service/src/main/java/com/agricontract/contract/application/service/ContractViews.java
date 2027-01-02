package com.agricontract.contract.application.service;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.ActivationRecoveryView;
import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.ContractOverview;
import com.agricontract.contract.application.dto.ContractOverview.EndReason;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.application.dto.RemedyDecisionView;
import com.agricontract.contract.application.dto.ReplacementView;
import com.agricontract.contract.application.dto.TerminalDecisionView;
import com.agricontract.contract.application.dto.TerminationView;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.activation.ActivationCancelRequest;
import com.agricontract.contract.domain.model.activation.ActivationRecovery;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.history.ContractMoment;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.termination.TerminationRights;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ActivationCancelRequestRepository;
import com.agricontract.contract.domain.repository.ActivationRecoveryRepository;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ContractMomentRepository;
import com.agricontract.contract.domain.repository.ContractTerminationRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.MutualTerminationProposalRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.domain.repository.ReplacementProposalRepository;
import com.agricontract.contract.domain.repository.SignatureRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The read model of a coffee contract, one place for getContract, listContracts and the work list (#1051). Plain reads,
 * in the caller's transaction.
 */
@Service
@RequiredArgsConstructor
public class ContractViews {
    private final ActivationRecoveryRepository activationRecoveries;
    private final ActivationCancelRequestRepository cancelRequests;
    private final MilestoneRepository milestones;
    private final BreachCaseRepository breachCases;
    private final RemedyDecisionRepository remedyDecisions;
    private final MutualTerminationProposalRepository terminationProposals;
    private final ReplacementProposalRepository replacementProposals;
    private final ContractTerminationRepository terminations;
    private final ContractMomentRepository moments;
    private final SignatureRepository signatures;
    private final MilestoneSummaries summaries;
    private final MilestoneGuides guides;
    private final VietnamBusinessDays calendar;
    private final Clock clock;

    /** @param milestones what each milestone waits for; empty when the contract is not ACTIVE and has no open case */
    public record Loaded(ContractGuide.Facts facts, ActivationRecovery recovery,
                         List<MilestoneGuides.Loaded> milestones) {
    }

    /** What {@link ContractGuide} needs, as {@code viewerId} sees the contract. */
    public Loaded load(Contract contract, String viewerId) {
        String id = contract.getContractId().value();
        Instant now = clock.instant();
        boolean active = contract.getStatus() == ContractStatus.ACTIVE;
        boolean operating = active && contract.getPendingTerminalDecisionId() == null;
        List<Milestone> all = milestones.findByContractId(id);
        Set<String> inCase = all.isEmpty() ? Set.of() : breachCases.milestonesWithOpenCase(id);
        List<MilestoneGuides.Loaded> guided = active || !inCase.isEmpty()
                ? all.stream().map(m -> !inCase.contains(m.milestoneId()) && idle(m)
                        ? guides.idle(contract, m, viewerId) : guides.load(contract, m, viewerId)).toList()
                : List.of();
        ActivationRecovery recovery = activationRecoveries.findByContractId(id).orElse(null);
        Set<SignerRole> cancelAsked = recovery == null ? Set.of() : cancelRequests.findStanding(id).stream()
                .map(ActivationCancelRequest::partyRole).collect(Collectors.toSet());
        ContractGuide.Facts facts = new ContractGuide.Facts(contract, contract.roleOf(viewerId).orElse(null), now, all,
                terminationProposals.findByContractId(id), replacementProposals.findByContractId(id),
                contract.isReplacementDraft() ? replacementProposals.findByReplacementContractId(id).orElse(null)
                        : null,
                operating && !breachCases.undecidedReasons(id).isEmpty(), recovery != null, cancelAsked,
                operating ? new TerminationRights(remedyDecisions.findCurrentFaults(id), all, calendar, now).open()
                        : List.of(),
                guided.stream().map(g -> MilestoneGuide.nextStep(g.facts())).toList());
        return new Loaded(facts, recovery, guided);
    }

    private static boolean idle(Milestone m) {
        return m.status() == MilestoneStatus.SETTLED
                || (m.status() == MilestoneStatus.CREATED && m.fundingStatus() != FundingStatus.FUNDING_FAILED);
    }

    public CoffeeContractView of(Contract contract, String viewerId) {
        Loaded loaded = load(contract, viewerId);
        ContractGuide.Facts facts = loaded.facts();
        boolean operating = contract.getStatus() == ContractStatus.ACTIVE
                && contract.getPendingTerminalDecisionId() == null;
        List<MilestoneSummary> summary = loaded.milestones().isEmpty()
                ? facts.milestones().stream().map(m -> summaries.of(contract, m)).toList()
                : loaded.milestones().stream().map(MilestoneGuides.Loaded::summary).toList();
        // D99: the final money decision the contract waits on (or waited on).
        TerminalDecisionView terminal = contract.getPendingTerminalDecisionId() == null ? null
                : remedyDecisions.findById(contract.getPendingTerminalDecisionId())
                        .map(d -> new TerminalDecisionView(contract.getPendingTerminalStatus(),
                                contract.getStatus() == contract.getPendingTerminalStatus(),
                                RemedyDecisionView.from(d)))
                        .orElse(null);
        return CoffeeContractView.from(contract)
                .withActivationRecovery(loaded.recovery() == null ? null : ActivationRecoveryView.from(
                        loaded.recovery(), facts.cancelAsked().stream().map(Enum::name).sorted().toList()))
                .withExecution(summary, terminal, TerminationView.of(facts.terminations(), facts.rights(), operating,
                        facts.now()))
                .withReplacement(ReplacementView.of(contract, facts.replacements(), facts.now()))
                .withOverview(overview(contract, facts));
    }

    private ContractOverview overview(Contract contract, ContractGuide.Facts facts) {
        String id = contract.getContractId().value();
        var terms = contract.getCoffeeTerms().snapshot();
        ContractMoment ending = ended(contract.getStatus()) ? moments.findEnding(id).orElse(null) : null;
        return new ContractOverview(contract.getProductName(), contract.getBuyerOrgName(),
                contract.getSellerOrgName(), contract.getCreatedAt(), contract.getUpdatedAt(),
                terms.totalContractValue(), terms.buyerDepositAmount(), terms.sellerDepositAmount(),
                ContractGuide.actions(facts), ContractGuide.nextStep(facts),
                signatures.findByContractId(id).stream()
                        .filter(s -> Objects.equals(s.signedContentHash(),
                                contract.getCoffeeTerms().signedContentHash()))
                        .map(s -> new ContractOverview.SignedBy(s.signerRole(), s.signedAt())).toList(),
                endReason(contract, ending),
                contract.getStatus() == ContractStatus.SETTLED ? contract.getSettledAt()
                        : ending == null ? null : ending.occurredAt(), null);
    }

    public static boolean ended(ContractStatus status) {
        return switch (status) {
            case SETTLED, TERMINATED, WITHDRAWN, SUPERSEDED, ACTIVATION_FAILED -> true;
            default -> false;
        };
    }

    private EndReason endReason(Contract contract, ContractMoment ending) {
        return switch (contract.getStatus()) {
            case WITHDRAWN -> ending == null ? null : ending.actor() == null ? EndReason.OFFER_EXPIRED
                    : ending.actor() == SignerRole.BUYER ? EndReason.WITHDRAWN_BY_BUYER
                    : EndReason.WITHDRAWN_BY_SELLER;
            case TERMINATED, SUPERSEDED -> contract.getPendingTerminalDecisionId() == null ? null
                    : terminations.findByRemedyDecisionId(contract.getPendingTerminalDecisionId())
                            .map(t -> EndReason.valueOf(t.terminationType().name())).orElse(null);
            case ACTIVATION_FAILED -> EndReason.ACTIVATION_FAILED;
            default -> null;
        };
    }
}
