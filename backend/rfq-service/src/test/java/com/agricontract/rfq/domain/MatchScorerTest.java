package com.agricontract.rfq.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.rfq.domain.matching.Criterion;
import com.agricontract.rfq.domain.matching.CriterionScore;
import com.agricontract.rfq.domain.matching.ListingCandidate;
import com.agricontract.rfq.domain.matching.MatchScore;
import com.agricontract.rfq.domain.matching.MatchScorer;
import com.agricontract.rfq.domain.matching.QualitySpec;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** rfq-service design §3.2, including the examples the design lists. */
class MatchScorerTest {

    private final MatchScorer scorer = new MatchScorer();

    private ListingCandidate with(QualitySpec spec, String price, String available, java.time.LocalDate date) {
        return Fixtures.listing(UUID.randomUUID(), UUID.randomUUID(), spec, price, available, date);
    }

    private static QualitySpec spec(String moisture, String foreign, String blackBroken) {
        return new QualitySpec(new BigDecimal(moisture), new BigDecimal(foreign), new BigDecimal(blackBroken));
    }

    @Test
    void perfectListingScoresExactly100() {
        MatchScore score = scorer.score(Fixtures.terms(), Fixtures.perfect());
        assertThat(score.total()).isEqualByComparingTo("100");
        assertThat(score.exact()).isEqualTo("100.0");
        assertThat(score.criteria()).extracting(CriterionScore::criterion).containsExactly(Criterion.QUALITY,
                Criterion.PRICE, Criterion.AVAILABILITY_DATE, Criterion.PROVINCE, Criterion.QUANTITY);
    }

    @Test
    void designExampleNoAvailabilityDateIs85() {
        assertThat(scorer.score(Fixtures.terms(), with(spec("12.5", "1", "5"), "50000.00", "10000", null)).total())
                .isEqualByComparingTo("85");
    }

    @Test
    void designExampleFivePercentOverCeilingIs85() {
        assertThat(scorer.score(Fixtures.terms(), with(spec("12.5", "1", "5"), "52500.00", "10000",
                Fixtures.NEED_BY)).total()).isEqualByComparingTo("85");
    }

    @Test
    void designExampleTwoOfTenTonnesIs96() {
        assertThat(scorer.score(Fixtures.terms(), with(spec("12.5", "1", "5"), "50000.00", "2000",
                Fixtures.NEED_BY)).total()).isEqualByComparingTo("96");
    }

    @Test
    void designExampleOneMetricTenPercentOverIs93Point3() {
        MatchScore score = scorer.score(Fixtures.terms(), with(spec("13.75", "1", "5"), "50000.00", "10000",
                Fixtures.NEED_BY));
        assertThat(score.displayScore()).isEqualByComparingTo("93.3");
        assertThat(score.passes()).isTrue();
    }

    @Test
    void designExampleTwoMetricsFullyOverIs73Point3AndFails() {
        MatchScore score = scorer.score(Fixtures.terms(), with(spec("15.00", "1.20", "5"), "50000.00", "10000",
                Fixtures.NEED_BY));
        assertThat(score.displayScore()).isEqualByComparingTo("73.3");
        assertThat(score.passes()).isFalse();
    }

    @Test
    void exactly75Passes() {
        // quality 40 + price 30 + no date 0 + province 0 + quantity 5 = 75
        ListingCandidate listing = with(spec("12.5", "1", "5"), "50000.00", "10000", null);
        MatchScore score = scorer.score(Fixtures.terms(List.of("01")), listing);
        assertThat(score.total()).isEqualByComparingTo("75");
        assertThat(score.passes()).isTrue();
    }

    @Test
    void score74Point99FailsEvenThoughItDisplaysAs75() {
        // quantity 9 980 of 10 000 kg: 5 × 0.998 = 4.99, total 74.99
        ListingCandidate listing = with(spec("12.5", "1", "5"), "50000.00", "9980", null);
        MatchScore score = scorer.score(Fixtures.terms(List.of("01")), listing);
        assertThat(score.total()).isEqualByComparingTo("74.99");
        assertThat(score.displayScore()).isEqualByComparingTo("75.0");
        assertThat(score.passes()).isFalse();
    }

    @Test
    void legacyListingWithoutQualitySpecGetsZeroQuality() {
        MatchScore score = scorer.score(Fixtures.terms(), with(null, "50000.00", "10000", Fixtures.NEED_BY));
        assertThat(score.total()).isEqualByComparingTo("60");
        assertThat(score.criteria().getFirst().points()).isEqualByComparingTo("0");
    }

    @Test
    void lateAvailabilityDecaysOverFourteenDays() {
        MatchScore sevenDaysLate = scorer.score(Fixtures.terms(), with(spec("12.5", "1", "5"), "50000.00", "10000",
                Fixtures.NEED_BY.plusDays(7)));
        assertThat(sevenDaysLate.total()).isEqualByComparingTo("92.5");
        MatchScore fifteenDaysLate = scorer.score(Fixtures.terms(), with(spec("12.5", "1", "5"), "50000.00", "10000",
                Fixtures.NEED_BY.plusDays(15)));
        assertThat(fifteenDaysLate.total()).isEqualByComparingTo("85");
    }

    @Test
    void provinceMatchesWhenAnyPlotIsInTheWantedProvinces() {
        assertThat(scorer.score(Fixtures.terms(List.of("66", "67")), Fixtures.perfect()).total())
                .isEqualByComparingTo("100");
        assertThat(scorer.score(Fixtures.terms(List.of("01")), Fixtures.perfect()).total())
                .isEqualByComparingTo("90");
    }

    @Test
    void exactScoreHasAtLeastOneDecimalAndNoFloatNoise() {
        MatchScore score = scorer.score(Fixtures.terms(), with(spec("13.75", "1", "5"), "50000.00", "10000",
                Fixtures.NEED_BY));
        assertThat(score.exact()).matches("^[0-9]{1,3}\\.[0-9]+$").startsWith("93.33333");
    }
}
