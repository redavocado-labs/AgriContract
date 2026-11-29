package com.agricontract.product.domain.model;

import com.agricontract.product.domain.model.vo.PlotOverlap;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlotReviewTest {

    private static final Instant T0 = Instant.parse("2026-11-29T01:00:00Z");
    private static final Instant T1 = Instant.parse("2026-11-29T02:00:00Z");

    private static PlotReviewFindings overlap(String other, String percent) {
        return new PlotReviewFindings(EnumSet.of(PlotReviewReason.OVERLAP),
                List.of(new PlotOverlap(new RegistryEntryId(other), new BigDecimal(percent))));
    }

    // a POINT of 1.5 ha
    private static final PlotShape SHAPE = new PlotShape("a".repeat(64), new BigDecimal("1.5"));

    private static PlotReview open() {
        return PlotReview.open(new PlotReviewId("review-1"), new RegistryEntryId("plot-1"), SHAPE,
                overlap("plot-9", "12.5"), T0);
    }

    @Test
    void opens_withItsFindings() {
        PlotReview review = open();

        assertThat(review.getStatus()).isEqualTo(PlotReviewStatus.OPEN);
        assertThat(review.getReasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(review.largestOverlapPercent()).hasValueSatisfying(p -> assertThat(p).isEqualByComparingTo("12.5"));
        assertThat(review.getOpenedAt()).isEqualTo(T0);
    }

    @Test
    void laterFindings_addReasonsToTheOpenReview_andKeepTheLargestOverlapFirst() {
        PlotReview review = open();

        review.addFindings(PlotReviewFindings.forestRisk());
        review.addFindings(overlap("plot-8", "40"));

        assertThat(review.getReasons()).containsExactlyInAnyOrder(PlotReviewReason.OVERLAP,
                PlotReviewReason.FOREST_RISK);
        assertThat(review.getOverlaps()).extracting(o -> o.otherRegistryEntryId().value())
                .containsExactly("plot-8", "plot-9");
        assertThat(review.largestOverlapPercent()).hasValueSatisfying(p -> assertThat(p).isEqualByComparingTo("40"));
    }

    @Test
    void accept_closesAsAccepted() {
        PlotReview review = open();

        review.decide(PlotReviewDecisionType.ACCEPT, "Shared household garden", "operator-1", T1);

        assertThat(review.getStatus()).isEqualTo(PlotReviewStatus.ACCEPTED);
        assertThat(review.getDecisions()).singleElement().satisfies(d -> {
            assertThat(d.note()).isEqualTo("Shared household garden");
            assertThat(d.operatorId()).isEqualTo("operator-1");
            assertThat(d.decidedAt()).isEqualTo(T1);
        });
    }

    @Test
    void confirmRisk_closesAsRiskConfirmed() {
        PlotReview review = open();

        review.decide(PlotReviewDecisionType.CONFIRM_RISK, "Inside natural forest", "operator-1", T1);

        assertThat(review.getStatus()).isEqualTo(PlotReviewStatus.RISK_CONFIRMED);
    }

    @Test
    void requestEvidence_staysOpen_andNewEvidenceSendsItBackToOpen() {
        PlotReview review = open();

        review.decide(PlotReviewDecisionType.REQUEST_EVIDENCE, "Please upload the extract", "operator-1", T1);
        assertThat(review.getStatus()).isEqualTo(PlotReviewStatus.NEEDS_EVIDENCE);
        assertThat(review.getStatus().isOpen()).isTrue();

        assertThat(review.evidenceSubmitted()).isTrue();
        assertThat(review.getStatus()).isEqualTo(PlotReviewStatus.OPEN);
        // evidence on a review that is not waiting for it changes nothing
        assertThat(review.evidenceSubmitted()).isFalse();
    }

    @Test
    void closedReview_takesNoFurtherDecision() {
        PlotReview review = open();
        review.decide(PlotReviewDecisionType.ACCEPT, "ok", "operator-1", T1);

        assertThatThrownBy(() -> review.decide(PlotReviewDecisionType.CONFIRM_RISK, "no", "operator-1", T1))
                .isInstanceOf(PlotReviewClosed.class);
        assertThatThrownBy(() -> review.addFindings(PlotReviewFindings.forestRisk()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(review.evidenceSubmitted()).isFalse();
    }

    @Test
    void everyDecision_needsANote() {
        assertThatThrownBy(() -> open().decide(PlotReviewDecisionType.ACCEPT, " ", "operator-1", T1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> open().decide(PlotReviewDecisionType.ACCEPT, "x".repeat(1001), "operator-1", T1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aReviewNeedsAReason() {
        assertThatThrownBy(() -> PlotReview.open(new PlotReviewId("r"), new RegistryEntryId("p"), SHAPE,
                new PlotReviewFindings(EnumSet.noneOf(PlotReviewReason.class), List.of()), T0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // D113: a decision belongs to the shape it was made on; for a POINT the declared area is part of it
    @Test
    void belongsToTheShapeItWasOpenedOn() {
        PlotReview review = open();

        assertThat(review.isOn(new PlotShape("a".repeat(64), new BigDecimal("1.5000")))).isTrue();
        assertThat(review.isOn(new PlotShape("a".repeat(64), new BigDecimal("2.5")))).isFalse();
        assertThat(review.isOn(new PlotShape("b".repeat(64), new BigDecimal("1.5")))).isFalse();
        assertThat(review.isOn(new PlotShape("a".repeat(64), null))).isFalse();
    }
}
