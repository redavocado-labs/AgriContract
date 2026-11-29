package com.agricontract.contract.domain.model.replacement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.consent.SignerRole;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** D128: one open proposal at a time, 3 per party with expired ones counted, only the other party confirms. */
class ReplacementRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-31T03:00:00Z");

    @Test
    void anOpenProposal_blocksBothParties_andALapsedOneDoesNot() {
        List<ReplacementProposal> open = List.of(proposal(SignerRole.BUYER, 1, NOW.plusSeconds(60), null));
        assertThatThrownBy(() -> ReplacementRules.nextProposalNumber(SignerRole.SELLER, open, NOW))
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT));
        assertThatThrownBy(() -> ReplacementRules.nextProposalNumber(SignerRole.BUYER, open, NOW))
                .isInstanceOf(ContractConflictException.class);

        List<ReplacementProposal> lapsed = List.of(proposal(SignerRole.BUYER, 1, NOW, null));
        assertThat(ReplacementRules.nextProposalNumber(SignerRole.BUYER, lapsed, NOW)).isEqualTo(2);
        assertThat(ReplacementRules.nextProposalNumber(SignerRole.SELLER, lapsed, NOW)).isEqualTo(1);
    }

    @Test
    void aClosedDraft_isNoLongerOpen_butStillCountsTowardTheLimit() {
        List<ReplacementProposal> used = List.of(
                proposal(SignerRole.SELLER, 1, NOW.minusSeconds(1), null),
                proposal(SignerRole.SELLER, 2, NOW.plusSeconds(60), NOW.minusSeconds(5)),
                proposal(SignerRole.SELLER, 3, NOW.minusSeconds(1), null));
        assertThatThrownBy(() -> ReplacementRules.nextProposalNumber(SignerRole.SELLER, used, NOW))
                .isInstanceOfSatisfying(ContractConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ContractConflictException.MUTUAL_PROPOSAL_LIMIT));
    }

    @Test
    void onlyTheOtherPartyConfirms_andASecondConfirmIsANoOp() {
        ReplacementProposal open = proposal(SignerRole.SELLER, 1, NOW.plusSeconds(60), null);
        assertThatThrownBy(() -> ReplacementRules.confirmable(SignerRole.SELLER, List.of(open), NOW))
                .isInstanceOf(ContractConflictException.class);
        assertThat(ReplacementRules.confirmable(SignerRole.BUYER, List.of(open), NOW)).contains(open);
        assertThat(ReplacementRules.confirmable(SignerRole.BUYER, List.of(open.confirmed(NOW)), NOW)).isEmpty();
        assertThatThrownBy(() -> ReplacementRules.confirmable(SignerRole.BUYER, List.of(), NOW))
                .isInstanceOf(ContractConflictException.class);
    }

    private static ReplacementProposal proposal(SignerRole by, int number, Instant expiresAt, Instant closedAt) {
        return new ReplacementProposal("draft-" + by + number, "contract-1", by, expiresAt.minusSeconds(3600),
                expiresAt, number, null, closedAt);
    }
}
