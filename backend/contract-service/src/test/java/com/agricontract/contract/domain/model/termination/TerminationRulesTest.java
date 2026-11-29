package com.agricontract.contract.domain.model.termination;

import static com.agricontract.contract.domain.model.termination.TerminationCalculatorTest.milestone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.model.vo.ContractTerms;
import com.agricontract.contract.domain.model.vo.Money;
import com.agricontract.contract.domain.model.vo.Quantity;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** D105: when a contract can be terminated, and the mutual proposal rules. */
class TerminationRulesTest {
    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");
    private static final String CONTRACT = UUID.randomUUID().toString();

    // ---- TerminationGuard ----

    @Test
    void anActiveContract_withAFundedButNotWeighedBatch_canBeTerminated() {
        assertThatCode(() -> TerminationGuard.requireTerminable(contract(ContractStatus.ACTIVE, null),
                TerminationCalculatorTest.example())).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = MilestoneStatus.class, names = {"SELLER_WEIGHED", "BUYER_RECEIVED",
            "AWAITING_SELLER_RESPONSE", "CONTESTED", "FORCE_MAJEURE_PENDING_REVIEW"})
    void aMilestoneInDelivery_blocksTermination(MilestoneStatus status) {
        assertConflict(() -> TerminationGuard.requireTerminable(contract(ContractStatus.ACTIVE, null),
                        List.of(milestone(UUID.randomUUID().toString(), 1, status, FundingStatus.LOCKED))),
                ContractConflictException.DELIVERY_IN_PROGRESS);
    }

    @Test
    void aFundingLockInFlight_blocksTermination() {
        assertConflict(() -> TerminationGuard.requireTerminable(contract(ContractStatus.ACTIVE, null),
                        List.of(milestone(UUID.randomUUID().toString(), 1, MilestoneStatus.CREATED,
                                FundingStatus.FUNDING_PENDING))),
                ContractConflictException.DELIVERY_IN_PROGRESS);
    }

    @Test
    void aContractWaitingForItsTerminalMoney_isFrozen() {
        Contract terminating = contract(ContractStatus.ACTIVE, ContractStatus.TERMINATED);

        assertConflict(() -> TerminationGuard.requireTerminable(terminating, List.of()),
                ContractConflictException.TERMINATING);
        assertConflict(() -> TerminationGuard.requireOperating(terminating), ContractConflictException.TERMINATING);
        assertThatCode(() -> TerminationGuard.requireOperating(contract(ContractStatus.ACTIVE, null)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = ContractStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void onlyAnActiveContract_canBeTerminated(ContractStatus status) {
        assertConflict(() -> TerminationGuard.requireTerminable(contract(status, null), List.of()),
                ContractConflictException.NOT_TERMINABLE);
    }

    // ---- MutualTerminationRules ----

    @Test
    void firstProposal_isNumberOne_andTheProposerRepeating_isANoOp() {
        assertThat(MutualTerminationRules.nextProposalNumber(SignerRole.BUYER, List.of(), NOW)).contains(1);

        List<MutualTerminationProposal> open = List.of(proposal(SignerRole.BUYER, 1, NOW.minusSeconds(60), null));
        assertThat(MutualTerminationRules.nextProposalNumber(SignerRole.BUYER, open, NOW)).isEmpty();
    }

    @Test
    void theOtherParty_cannotProposeOverAnOpenProposal_itMustConfirm() {
        List<MutualTerminationProposal> open = List.of(proposal(SignerRole.BUYER, 1, NOW.minusSeconds(60), null));

        assertConflict(() -> MutualTerminationRules.nextProposalNumber(SignerRole.SELLER, open, NOW),
                ContractConflictException.MUTUAL_PROPOSAL_CONFLICT);
        assertThat(MutualTerminationRules.confirmable(SignerRole.SELLER, open, NOW)).isEqualTo(open.get(0));
    }

    @Test
    void theProposer_cannotConfirmItsOwnProposal() {
        List<MutualTerminationProposal> open = List.of(proposal(SignerRole.BUYER, 1, NOW.minusSeconds(60), null));

        assertConflict(() -> MutualTerminationRules.confirmable(SignerRole.BUYER, open, NOW),
                ContractConflictException.MUTUAL_PROPOSAL_CONFLICT);
    }

    @Test
    void anExpiredProposal_cannotBeConfirmed_andANewOneTakesTheNextNumber() {
        Instant made = NOW.minus(Duration.ofDays(10));
        List<MutualTerminationProposal> expired = List.of(proposal(SignerRole.BUYER, 1, made, null));

        assertConflict(() -> MutualTerminationRules.confirmable(SignerRole.SELLER, expired, NOW),
                ContractConflictException.MUTUAL_PROPOSAL_CONFLICT);
        assertThat(MutualTerminationRules.nextProposalNumber(SignerRole.BUYER, expired, NOW)).contains(2);
        assertThat(MutualTerminationRules.nextProposalNumber(SignerRole.SELLER, expired, NOW))
                .as("the limit is per party").contains(1);
    }

    @Test
    void aFourthProposal_isRefused_expiredOnesCount() {
        List<MutualTerminationProposal> three = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            three.add(proposal(SignerRole.SELLER, i, NOW.minus(Duration.ofDays(10L * i)), null));
        }

        assertConflict(() -> MutualTerminationRules.nextProposalNumber(SignerRole.SELLER, three, NOW),
                ContractConflictException.MUTUAL_PROPOSAL_LIMIT);
    }

    @Test
    void aProposalIsOpenUntilItsExpiry_exclusive_andNotOnceConfirmed() {
        MutualTerminationProposal p = proposal(SignerRole.BUYER, 1, NOW.minusSeconds(60), null);

        assertThat(p.openAt(NOW)).isTrue();
        assertThat(p.openAt(p.expiresAt())).isFalse();
        assertThat(p.confirmed(NOW).openAt(NOW)).isFalse();
        assertThatThrownBy(() -> new MutualTerminationProposal("p", CONTRACT, SignerRole.BUYER, NOW, NOW, 1, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MutualTerminationProposal("p", CONTRACT, SignerRole.BUYER, NOW,
                NOW.plusSeconds(1), 4, null)).isInstanceOf(IllegalArgumentException.class);
    }

    private static MutualTerminationProposal proposal(SignerRole by, int number, Instant at, Instant confirmedAt) {
        return new MutualTerminationProposal(UUID.randomUUID().toString(), CONTRACT, by, at,
                at.plus(Duration.ofDays(3)), number, confirmedAt);
    }

    private static void assertConflict(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOf(ContractConflictException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    private static Contract contract(ContractStatus status, ContractStatus pending) {
        ContractTerms terms = new ContractTerms(new Quantity(new BigDecimal("1000"), "KG"),
                new Money(new BigDecimal("100000000"), "VND"), LocalDate.of(2027, 1, 15), new BigDecimal("0.10"),
                new BigDecimal("0.10"), null);
        return Contract.reconstitute(new ContractId(UUID.randomUUID().toString()), UUID.randomUUID().toString(),
                "buyer-1", "seller-1", "Coffee", "Buyer Co", "Seller Co", "buyer@example.com", "seller@example.com",
                terms, null, status, Map.of(), 1L, null, pending == null ? null : UUID.randomUUID().toString(),
                pending, null);
    }
}
