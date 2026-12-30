package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewCheckSubject;
import com.agricontract.user.domain.model.vo.ReviewOutcome;
import com.agricontract.user.domain.model.vo.TradingRole;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationReviewTest {

    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");

    @Test
    void approveProposal_waitsForADifferentChecker() {
        OrganizationReview review = review();
        review.propose("op-a", proposal(ReviewOutcome.APPROVE, ReviewCheckResult.MATCH), NOW);
        assertThat(review.getStage()).isEqualTo(OrganizationReviewStage.WAITING_CHECKER);

        assertThatThrownBy(() -> review.decide("op-a", true, null, null, NOW))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("SAME_OPERATOR"));
        review.decide("op-b", true, null, null, NOW);
        assertThat(review.getStage()).isEqualTo(OrganizationReviewStage.APPROVED);
        assertThat(review.getDecidedAt()).isEqualTo(NOW);
    }

    @Test
    void requestDocumentsRejectAndEnhancedReview_takeEffectOnTheProposal() {
        OrganizationReview docs = review();
        docs.propose("op-a", new ReviewProposal(ReviewOutcome.REQUEST_DOCUMENTS,
                List.of(check(ReviewCheckResult.UNAVAILABLE)), List.of("ĐKKD"), null), NOW);
        assertThat(docs.getStage()).isEqualTo(OrganizationReviewStage.NEEDS_MORE_DOCUMENTS);
        docs.documentsAdded();
        assertThat(docs.getStage()).isEqualTo(OrganizationReviewStage.WAITING_MAKER);
        assertThat(docs.getProposal()).isNull();

        OrganizationReview rejected = review();
        rejected.propose("op-a", new ReviewProposal(ReviewOutcome.REJECT, List.of(check(ReviewCheckResult.MISMATCH)),
                null, "Giấy giả"), NOW);
        assertThat(rejected.getStage()).isEqualTo(OrganizationReviewStage.REJECTED);
        assertThat(rejected.isDecided()).isTrue();

        OrganizationReview enhanced = review();
        enhanced.propose("op-a", proposal(ReviewOutcome.SEND_TO_ENHANCED_REVIEW, ReviewCheckResult.MATCH), NOW);
        assertThat(enhanced.getStage()).isEqualTo(OrganizationReviewStage.ENHANCED_REVIEW);
        enhanced.propose("op-b", proposal(ReviewOutcome.APPROVE, ReviewCheckResult.MATCH), NOW);
        assertThat(enhanced.getStage()).isEqualTo(OrganizationReviewStage.WAITING_CHECKER);
    }

    @Test
    void proposalOfALockedMaker_isCancelledOnlyWhileWaitingForTheChecker() {
        OrganizationReview review = review();
        review.propose("op-a", proposal(ReviewOutcome.APPROVE, ReviewCheckResult.MATCH), NOW);

        assertThat(review.cancelProposalOfLockedMaker("op-b")).isFalse();
        assertThat(review.cancelProposalOfLockedMaker("op-a")).isTrue();

        assertThat(review.getStage()).isEqualTo(OrganizationReviewStage.WAITING_MAKER);
        assertThat(review.getMakerOperatorId()).isNull();
        assertThat(review.getCancellationReason()).isEqualTo(OrganizationReview.PROPOSER_LOCKED);
        assertThatThrownBy(() -> review.decide("op-b", true, null, null, NOW))
                .isInstanceOfSatisfying(OrganizationReviewConflictException.class,
                        e -> assertThat(e.getReason()).isEqualTo("ORGANIZATION_REVIEW_STATE_CONFLICT"));
        assertThat(review.cancelProposalOfLockedMaker("op-a")).isFalse();
    }

    @Test
    void approvingAMismatchNeedsAnOverrideReason_andAProposalNeedsWaitingMaker() {
        OrganizationReview review = review();
        review.propose("op-a", proposal(ReviewOutcome.APPROVE, ReviewCheckResult.MISMATCH), NOW);
        assertThatThrownBy(() -> review.decide("op-b", true, null, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> review.propose("op-c", proposal(ReviewOutcome.APPROVE, ReviewCheckResult.MATCH), NOW))
                .isInstanceOf(OrganizationReviewConflictException.class);
        review.decide("op-b", true, null, "Đã xác minh trực tiếp", NOW);
        assertThat(review.getOverrideReason()).isEqualTo("Đã xác minh trực tiếp");
    }

    @Test
    void proposalRules() {
        assertThatThrownBy(() -> new ReviewProposal(ReviewOutcome.APPROVE, List.of(), null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReviewProposal(ReviewOutcome.REQUEST_DOCUMENTS,
                List.of(check(ReviewCheckResult.MATCH)), List.of(), null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReviewProposal(ReviewOutcome.REJECT, List.of(check(ReviewCheckResult.MATCH)),
                null, " ")).isInstanceOf(IllegalArgumentException.class);
    }

    private static OrganizationReview review() {
        OrganizationApplication application = OrganizationApplication.submit("app-1", "user-1", "0312345678",
                OrganizationType.ENTERPRISE, TradingRole.SELLER, ApplicantCapacity.LEGAL_REPRESENTATIVE, null, null,
                null, null, "VCB", "0011234567", "CTY A", true, true, List.of("doc-1"), NOW, LocalDate.of(2026, 12, 22));
        return OrganizationReview.ofApplication("review-1", application, null, NOW);
    }

    private static ReviewProposal proposal(ReviewOutcome outcome, ReviewCheckResult result) {
        return new ReviewProposal(outcome, List.of(check(result)), null, null);
    }

    private static ReviewCheck check(ReviewCheckResult result) {
        return new ReviewCheck(ReviewCheckSubject.LEGAL_ENTITY, "dangkykinhdoanh.gov.vn", result, NOW);
    }
}
