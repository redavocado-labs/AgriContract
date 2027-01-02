package com.agricontract.contract.application.service;

import com.agricontract.contract.application.dto.ContractOverview.Action;
import com.agricontract.contract.application.dto.ContractOverview.NextStep;
import com.agricontract.contract.application.dto.MilestoneGuideViews;
import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MilestoneGuideViews.WaitingOn;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.model.termination.TerminationRights.Right;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The branches the MySQL test (MyWorkIntegrationTest) does not reach. */
class ContractGuideTest {
    private static final Instant NOW = Instant.parse("2027-01-04T02:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(86_400);

    private final Contract contract = mock(Contract.class);
    private List<Milestone> milestones = List.of();
    private List<MilestoneGuideViews.NextStep> steps = List.of();
    private List<MutualTerminationProposal> terminations = List.of();
    private List<ReplacementProposal> replacements = List.of();
    private ReplacementProposal own;
    private boolean undecided;
    private boolean lockFailed;
    private Set<SignerRole> cancelAsked = Set.of();
    private List<Right> rights = List.of();

    @Test
    void aFailedDepositLock_waitsForTheOperator_andEachPartyMayAskToCancelOnce() {
        status(ContractStatus.SIGNED);
        assertThat(next()).isEqualTo(new NextStep(WaitingOn.SYSTEM, StepType.DEPOSIT_LOCK, null, null));
        assertThat(can(SignerRole.BUYER)).isEmpty();
        lockFailed = true;
        cancelAsked = Set.of(SignerRole.BUYER);
        assertThat(next().waitingOn()).isEqualTo(WaitingOn.OPERATOR);
        assertThat(can(SignerRole.BUYER)).isEmpty();
        assertThat(can(SignerRole.SELLER)).containsExactly(Action.CANCEL_ACTIVATION);
        assertThat(can(null)).isEmpty();
    }

    @Test
    void aReplacementDraft_isSignedOnlyOnceConfirmed_andNeverEdited() {
        status(ContractStatus.OFFERED);
        when(contract.isReplacementDraft()).thenReturn(true);
        when(contract.getSignedRoles()).thenReturn(Set.of());
        own = replacement(null);
        assertThat(next()).isEqualTo(new NextStep(WaitingOn.BUYER, StepType.CONFIRM_REPLACEMENT, LATER, null));
        assertThat(can(SignerRole.BUYER)).containsExactly(Action.WITHDRAW);
        own = replacement(NOW);
        assertThat(next()).isEqualTo(new NextStep(WaitingOn.BOTH, StepType.SIGN, LATER, null));
        assertThat(can(SignerRole.BUYER)).containsExactly(Action.SIGN, Action.WITHDRAW);
    }

    @Test
    void anOpenReplacement_isConfirmedByTheOther_unlessACaseIsUndecided() {
        status(ContractStatus.ACTIVE);
        replacements = List.of(replacement(null));
        assertThat(can(SignerRole.BUYER)).containsExactly(Action.CONFIRM_REPLACEMENT);
        assertThat(can(SignerRole.SELLER)).isEmpty();
        undecided = true;
        assertThat(can(SignerRole.BUYER)).isEmpty();
    }

    @Test
    void theRightToTerminate_isItsHoldersOnly_andNotWhileBlocked() {
        status(ContractStatus.ACTIVE);
        rights = List.of(new Right("d", "b", SignerRole.BUYER, BreachReasonCode.NON_DELIVERY, LATER, false));
        assertThat(can(SignerRole.BUYER)).contains(Action.TERMINATE_FOR_BREACH);
        assertThat(can(SignerRole.SELLER)).doesNotContain(Action.TERMINATE_FOR_BREACH);
        rights = List.of(new Right("d", "b", SignerRole.BUYER, BreachReasonCode.NON_DELIVERY, LATER, true));
        assertThat(can(SignerRole.BUYER)).doesNotContain(Action.TERMINATE_FOR_BREACH);
    }

    @Test
    void aTerminatingContract_onlyWaitsForTheRefund_andAnEndedOneForNothing() {
        status(ContractStatus.ACTIVE);
        when(contract.getPendingTerminalDecisionId()).thenReturn("t");
        assertThat(next()).isEqualTo(new NextStep(WaitingOn.SYSTEM, StepType.REFUND, null, null));
        assertThat(can(SignerRole.BUYER)).isEmpty();
        status(ContractStatus.SETTLED);
        assertThat(next()).isNull();
        assertThat(can(SignerRole.BUYER)).isEmpty();
    }

    @Test
    void aMilestoneUnderWay_comesBeforeOneWaitingForItsFundingDate() {
        status(ContractStatus.ACTIVE);
        milestones = List.of(milestone("m-1", MilestoneStatus.CREATED), milestone("m-2", MilestoneStatus.IN_PROGRESS));
        steps = List.of(new MilestoneGuideViews.NextStep(WaitingOn.BUYER, StepType.FUNDING, NOW),
                new MilestoneGuideViews.NextStep(WaitingOn.SELLER, StepType.WEIGH, LATER));
        assertThat(next()).isEqualTo(new NextStep(WaitingOn.SELLER, StepType.WEIGH, LATER, "m-2"));
    }

    private void status(ContractStatus status) {
        when(contract.getStatus()).thenReturn(status);
    }

    private static Milestone milestone(String id, MilestoneStatus status) {
        Milestone m = mock(Milestone.class);
        when(m.milestoneId()).thenReturn(id);
        when(m.status()).thenReturn(status);
        return m;
    }

    /** Proposed by the seller. */
    private static ReplacementProposal replacement(Instant confirmedAt) {
        return new ReplacementProposal("c-2", "c-1", SignerRole.SELLER, NOW, LATER, 1, confirmedAt, null);
    }

    private NextStep next() {
        return ContractGuide.nextStep(facts(SignerRole.BUYER));
    }

    private List<Action> can(SignerRole role) {
        return ContractGuide.actions(facts(role));
    }

    private ContractGuide.Facts facts(SignerRole role) {
        return new ContractGuide.Facts(contract, role, NOW, milestones, terminations, replacements, own, undecided,
                lockFailed, cancelAsked, rights, steps);
    }
}
