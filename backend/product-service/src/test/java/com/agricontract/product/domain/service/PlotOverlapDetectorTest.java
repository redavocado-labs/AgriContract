package com.agricontract.product.domain.service;

import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** UC12 overlap rule (D104): 10% of the smaller plot, 10 m between points, same seller never compared. */
class PlotOverlapDetectorTest {

    private static final Instant NOW = Instant.parse("2026-11-29T03:00:00Z");
    private final PlotOverlapDetector detector = new PlotOverlapDetector(10, 10);

    private static PlotGeometry square(double lng, double lat, double side) {
        return PlotGeometries.polygon(List.of(new double[]{lng, lat}, new double[]{lng + side, lat},
                new double[]{lng + side, lat + side}, new double[]{lng, lat + side}, new double[]{lng, lat}), List.of());
    }

    private static PlotRegistryEntry plot(String id, String seller, PlotGeometry geometry) {
        PlotSource source = geometry.type() == GeometryType.POINT
                ? PlotSource.MANUAL_PIN : PlotSource.KML_IMPORT;
        return PlotRegistryEntry.register(new RegistryEntryId(id), seller, "Ho " + id, geometry, source, null,
                Province.DAK_LAK, NOW);
    }

    private static PlotGeometry pin(double lng, double lat) {
        return PlotGeometries.point(lng, lat, new BigDecimal("1.5"));
    }

    private PlotReviewFindings detect(PlotGeometry mine, PlotGeometry theirs) {
        return detector.detect(plot("mine", "seller-1", mine), List.of(plot("theirs", "seller-2", theirs)));
    }

    @Test
    void ninePercentOfTheSmallerPlot_isGpsNoise() {
        // two 0.01-degree squares sharing a 0.0009-degree strip: 9%
        assertThat(detect(square(108.00, 12.60, 0.01), square(108.0091, 12.60, 0.01)).isEmpty()).isTrue();
    }

    @Test
    void tenPercentOfTheSmallerPlot_opensAnOverlap() {
        PlotReviewFindings findings = detect(square(108.00, 12.60, 0.01), square(108.009, 12.60, 0.01));

        assertThat(findings.reasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(findings.overlaps()).singleElement().satisfies(o -> {
            assertThat(o.otherRegistryEntryId().value()).isEqualTo("theirs");
            assertThat(o.overlapPercent()).isEqualByComparingTo("10.00");
        });
    }

    @Test
    void smallPlotInsideABigOne_isAFullOverlapOfTheSmallerPlot() {
        PlotReviewFindings findings = detect(square(108.004, 12.604, 0.001), square(108.00, 12.60, 0.01));

        assertThat(findings.reasons()).containsExactly(PlotReviewReason.OVERLAP);
        assertThat(findings.overlaps().get(0).overlapPercent()).isEqualByComparingTo("100.00");
    }

    @Test
    void identicalShape_isADuplicate() {
        PlotReviewFindings findings = detect(square(108.00, 12.60, 0.01), square(108.00, 12.60, 0.01));

        assertThat(findings.reasons()).containsExactly(PlotReviewReason.DUPLICATE);
        assertThat(findings.overlaps().get(0).overlapPercent()).isEqualByComparingTo("100.00");
    }

    @Test
    void sameSellersPlots_areNeverCompared() {
        PlotRegistryEntry mine = plot("mine", "seller-1", square(108.00, 12.60, 0.01));
        PlotRegistryEntry alsoMine = plot("also-mine", "seller-1", square(108.00, 12.60, 0.01));

        assertThat(detector.detect(mine, List.of(alsoMine)).isEmpty()).isTrue();
    }

    @Test
    void pointsNineMetresApart_overlap_elevenMetresApart_doNot() {
        // 0.000081 degrees of latitude is about 9.0 m, 0.000099 about 11.0 m
        assertThat(detect(pin(108.05, 12.66), pin(108.05, 12.660081)).reasons())
                .containsExactly(PlotReviewReason.OVERLAP);
        assertThat(detect(pin(108.05, 12.66), pin(108.05, 12.660099)).isEmpty()).isTrue();
    }

    @Test
    void pointAndPolygon_areNotCompared() {
        assertThat(detect(pin(108.005, 12.605), square(108.00, 12.60, 0.01)).isEmpty()).isTrue();
    }

    @Test
    void thresholdsMustBeSensible() {
        assertThatThrownBy(() -> new PlotOverlapDetector(0, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PlotOverlapDetector(10, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void geoJson_isLongLatOrder() {
        assertThat(PlotGeometries.toGeoJson(pin(108.05, 12.66)))
                .containsEntry("type", "Point").containsEntry("coordinates", List.of(108.05, 12.66));
    }
}
