package com.agricontract.product.domain.model.vo;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.agricontract.product.domain.model.vo.EudrStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

// product design §2.2.6
class EudrStatusTest {

    @Test
    void onlyLowRiskPasses_everyOtherPlotStillWaitsForALayer() {
        assertThat(EudrStatus.ofPlot(GeoRiskLevel.LOW_RISK)).isEqualTo(PASS);
        assertThat(EudrStatus.ofPlot(GeoRiskLevel.HIGH_RISK)).isEqualTo(PENDING);
        assertThat(EudrStatus.ofPlot(GeoRiskLevel.INCONCLUSIVE)).isEqualTo(PENDING);
        assertThat(EudrStatus.ofPlot(null)).isEqualTo(PENDING);
    }

    @Test
    void aListingTakesTheWorstOfItsPlots() {
        assertThat(EudrStatus.worstOf(List.of(PASS, PASS))).isEqualTo(PASS);
        assertThat(EudrStatus.worstOf(List.of(PASS, PENDING))).isEqualTo(PENDING);
        assertThat(EudrStatus.worstOf(List.of(PENDING, INCONCLUSIVE, PASS))).isEqualTo(INCONCLUSIVE);
        assertThat(EudrStatus.worstOf(List.of(INCONCLUSIVE, NOT_PASS, PENDING))).isEqualTo(NOT_PASS);
        assertThat(EudrStatus.worstOf(List.of())).isEqualTo(PENDING);
    }
}
