package com.agricontract.contract.application.service;

import com.agricontract.contract.application.dto.ContractOverview.Action;
import com.agricontract.contract.application.dto.ContractOverview.NextStep;
import com.agricontract.contract.application.dto.MilestoneGuideViews;
import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MilestoneGuideViews.WaitingOn;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.model.replacement.ReplacementRules;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.model.termination.MutualTerminationRules;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.model.termination.TerminationRights.Right;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * What the caller may do on a contract now and who it waits for (#1051), the contract side of {@link MilestoneGuide}.
 * Pure. Each condition repeats the guard of the command it stands for; the command still decides.
 */
public final class ContractGuide {
    private final Facts f;
    private final Contract c;

    private ContractGuide(Facts facts) {
        this.f = facts;
        this.c = facts.contract();
    }

    /**
     * @param role          the caller's side, null for staff
     * @param replacements  the replacement proposals made on this contract
     * @param ownProposal   on a replacement draft, the proposal that made it; null on any other contract
     * @param undecidedCase a breach case or force majeure claim still waits for its decision or its contest window
     * @param lockFailed    escrow reported a failed deposit lock
     * @param cancelAsked   the parties with a standing activation cancel request
     * @param rights        the open rights to terminate for breach
     * @param steps         what each milestone waits for, parallel to {@code milestones}; entries may be null
     */
    public record Facts(Contract contract, SignerRole role, Instant now, List<Milestone> milestones,
                        List<MutualTerminationProposal> terminations, List<ReplacementProposal> replacements,
                        ReplacementProposal ownProposal, boolean undecidedCase, boolean lockFailed,
                        Set<SignerRole> cancelAsked, List<Right> rights, List<MilestoneGuideViews.NextStep> steps) {
    }

    public static List<Action> actions(Facts facts) {
        return new ContractGuide(facts).actions();
    }

    public static NextStep nextStep(Facts facts) {
        return new ContractGuide(facts).nextStep();
    }

    private List<Action> actions() {
        List<Action> can = new ArrayList<>();
        SignerRole me = f.role();
        if (me == null) {
            return can;
        }
        if (open()) {
            add(can, Action.EDIT_TERMS, c.getSignedRoles().isEmpty() && !c.isReplacementDraft());
            add(can, Action.SIGN, !c.getSignedRoles().contains(me) && signable());
            add(can, Action.WITHDRAW, true);
        }
        add(can, Action.CANCEL_ACTIVATION, c.getStatus() == ContractStatus.SIGNED && f.lockFailed()
                && !f.cancelAsked().contains(me));
        if (!terminable()) {
            return can;
        }
        MutualTerminationProposal ending = openTermination();
        ReplacementProposal replacing = openReplacement();
        add(can, Action.PROPOSE_TERMINATION, replacing == null && ending == null
                && MutualTerminationRules.used(me, f.terminations()) < MutualTerminationProposal.MAX_PER_PARTY);
        add(can, Action.CONFIRM_TERMINATION, replacing == null && ending != null && ending.proposedBy() != me);
        add(can, Action.TERMINATE_FOR_BREACH, f.rights().stream().anyMatch(r -> r.holderRole() == me && !r.blocked()));
        boolean replaceable = !f.undecidedCase() && ending == null;
        add(can, Action.PROPOSE_REPLACEMENT, replaceable && replacing == null
                && ReplacementRules.used(me, f.replacements()) < ReplacementProposal.MAX_PER_PARTY);
        add(can, Action.CONFIRM_REPLACEMENT, replaceable && replacing != null && replacing.confirmedAt() == null
                && replacing.proposedBy() != me);
        return can;
    }

    private NextStep nextStep() {
        return switch (c.getStatus()) {
            case OFFERED, NEGOTIATING -> signing();
            // A failed lock is retried by an OPERATOR; the parties may cancel meanwhile.
            case SIGNED -> of(f.lockFailed() ? WaitingOn.OPERATOR : WaitingOn.SYSTEM, StepType.DEPOSIT_LOCK, null);
            case ACTIVATION_REFUND_PENDING, REPLACEMENT_PENDING, SUPERSEDE_REFUND_PENDING -> refund();
            case ACTIVE -> c.getPendingTerminalDecisionId() != null ? refund() : running();
            default -> null;
        };
    }

    private NextStep signing() {
        ReplacementProposal own = f.ownProposal();
        if (own != null && own.confirmedAt() == null) {
            return of(other(own.proposedBy()), StepType.CONFIRM_REPLACEMENT, own.expiresAt());
        }
        Set<SignerRole> signed = c.getSignedRoles();
        WaitingOn by = signed.isEmpty() ? WaitingOn.BOTH : other(signed.iterator().next());
        return of(by, StepType.SIGN, signDeadline(f));
    }

    private NextStep running() {
        MutualTerminationProposal ending = openTermination();
        if (ending != null) {
            return of(other(ending.proposedBy()), StepType.CONFIRM_TERMINATION, ending.expiresAt());
        }
        ReplacementProposal replacing = openReplacement();
        if (replacing != null && replacing.confirmedAt() == null) {
            return of(other(replacing.proposedBy()), StepType.CONFIRM_REPLACEMENT, replacing.expiresAt());
        }
        // A milestone already under way comes before one that only waits for its funding date; then the soonest deadline.
        record Candidate(Milestone milestone, MilestoneGuideViews.NextStep step) {
        }
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < f.milestones().size(); i++) {
            if (f.steps().get(i) != null) {
                candidates.add(new Candidate(f.milestones().get(i), f.steps().get(i)));
            }
        }
        return candidates.stream().min(Comparator
                        .comparing((Candidate x) -> x.milestone().status() == MilestoneStatus.CREATED
                                && x.step().type() == StepType.FUNDING)
                        .thenComparing(x -> x.step().dueAt(), Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(x -> x.milestone().milestoneIndex()))
                .map(x -> new NextStep(x.step().waitingOn(), x.step().type(), x.step().dueAt(),
                        x.milestone().milestoneId()))
                .orElse(null);
    }

    /** When an unsigned offer lapses: its own validity, or the proposal's on a replacement draft (D128, D139). */
    public static Instant signDeadline(Facts facts) {
        return facts.ownProposal() != null ? facts.ownProposal().expiresAt() : facts.contract().getOfferExpiresAt();
    }

    private boolean open() {
        return c.getStatus() == ContractStatus.OFFERED || c.getStatus() == ContractStatus.NEGOTIATING;
    }

    /** A draft is signed only while its proposal is open and confirmed (ReplacementSigning). */
    private boolean signable() {
        return !c.isReplacementDraft() || (f.ownProposal() != null && f.ownProposal().openAt(f.now())
                && f.ownProposal().confirmedAt() != null);
    }

    /** TerminationGuard.requireTerminable, as a question. */
    private boolean terminable() {
        return c.getStatus() == ContractStatus.ACTIVE && c.getPendingTerminalDecisionId() == null
                && TerminationGuard.inDelivery(f.milestones()).isEmpty();
    }

    private MutualTerminationProposal openTermination() {
        return MutualTerminationRules.open(f.terminations(), f.now()).orElse(null);
    }

    private ReplacementProposal openReplacement() {
        return ReplacementRules.open(f.replacements(), f.now()).orElse(null);
    }

    private static NextStep refund() {
        return of(WaitingOn.SYSTEM, StepType.REFUND, null);
    }

    private static NextStep of(WaitingOn by, StepType type, Instant dueAt) {
        return new NextStep(by, type, dueAt, null);
    }

    private static WaitingOn other(SignerRole role) {
        return Objects.requireNonNull(role) == SignerRole.BUYER ? WaitingOn.SELLER : WaitingOn.BUYER;
    }

    private static void add(List<Action> actions, Action action, boolean allowed) {
        if (allowed) {
            actions.add(action);
        }
    }
}
