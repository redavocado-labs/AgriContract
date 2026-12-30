package com.agricontract.contract.domain.model.termination;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.agricontract.contract.domain.model.termination.TerminationCalculatorTest.milestone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** #1117: the stock a termination gives back to the listing. Every milestone here commits 10,000 kg. */
class ContractTerminationTest {
    private static final Instant NOW = Instant.parse("2026-12-30T03:00:00Z");

    private final Milestone settled = milestone("m1", 1, MilestoneStatus.SETTLED, FundingStatus.LOCKED);
    private final Milestone funded = milestone("m3", 3, MilestoneStatus.IN_PROGRESS, FundingStatus.LOCKED);
    private final Milestone planned = milestone("m4", 4, MilestoneStatus.CREATED, FundingStatus.NOT_REQUESTED);

    @Test
    void onlyTheAbandonedMilestonesCount_notTheSettledOne_norTheOneForceMajeureEnded() {
        Milestone lost = milestone("m2", 2, MilestoneStatus.CREATED, FundingStatus.NOT_REQUESTED);
        lost.claimForceMajeure();
        lost.settleByForceMajeure(NOW);

        assertThat(termination("m3", "m4").undeliveredQuantity(List.of(settled, lost, funded, planned)))
                .isEqualByComparingTo("20000");
    }

    @Test
    void aPartialForceMajeureApproval_returnsOnlyWhatTheSellerStillOwed() {
        planned.claimForceMajeure();
        planned.resumeAfterForceMajeure(MilestoneStatus.CREATED, 0, new BigDecimal("4000"));

        assertThat(termination("m3", "m4").undeliveredQuantity(List.of(funded, planned)))
                .isEqualByComparingTo("14000");
    }

    @Test
    void nothingAbandoned_isNull_neverZero() {
        assertThat(termination().undeliveredQuantity(List.of(settled))).isNull();
    }

    @Test
    void anAbandonedMilestoneThatCannotBeFound_isRefused_neverUndercounted() {
        assertThatThrownBy(() -> termination("m3", "gone").undeliveredQuantity(List.of(funded)))
                .isInstanceOf(IllegalStateException.class);
    }

    private static ContractTermination termination(String... abandoned) {
        return new ContractTermination(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                TerminationType.MUTUAL_TERMINATION, SignerRole.BUYER, null, null, List.of(abandoned), NOW);
    }
}
