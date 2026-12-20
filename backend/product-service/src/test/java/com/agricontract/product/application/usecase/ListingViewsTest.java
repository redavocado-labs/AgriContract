package com.agricontract.product.application.usecase;

import java.util.Set;
import com.agricontract.product.domain.repository.ProductRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.application.dto.ListingPlotSummary;
import com.agricontract.product.application.dto.ListingPlotSummary.ReviewOutcome;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.ForestBaselineAssessment;
import com.agricontract.product.domain.model.vo.ForestClass;
import com.agricontract.product.domain.model.vo.ForestOverlap;
import com.agricontract.product.domain.model.vo.GeoRiskLevel;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ListingPlot;
import com.agricontract.product.domain.model.vo.PlotReviewDecisionType;
import com.agricontract.product.domain.model.vo.PlotReviewFindings;
import com.agricontract.product.domain.model.vo.PlotReviewId;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.repository.PlotReviewRepository.PlotOnShape;
import com.agricontract.product.domain.model.vo.VerificationLevel;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** plots on the listing response (D104): the listing's copy plus the registry's current labels and review outcome. */
class ListingViewsTest {

    private static final Instant NOW = Instant.parse("2026-11-29T03:00:00Z");

    private final PlotRegistryRepository plotRegistryRepository = mock(PlotRegistryRepository.class);
    private final PlotReviewRepository plotReviewRepository = mock(PlotReviewRepository.class);
    private final ListingViews views = new ListingViews(plotRegistryRepository, plotReviewRepository, mock(ProductRepository.class));

    private static ListingPlot copy(String id, String label) {
        return new ListingPlot(new RegistryEntryId(id), label, PlotFixtures.point(), VerificationLevel.SELF_DECLARED);
    }

    private static Listing listing(String id, List<ListingPlot> plots) {
        return Listing.create(new ListingId(id), "seller-1", new ProductId("product-1"), "Ca phe Robusta",
                "https://cdn.test/cover.jpg", new BigDecimal("100"), new BigDecimal("10"), new BigDecimal("50000.00"),
                plots, GoodsFixtures.coffeeGoods());
    }

    private static PlotRegistryEntry live(String id, String label, GeoRiskLevel risk) {
        PlotRegistryEntry entry = PlotRegistryEntry.register(new RegistryEntryId(id), "seller-1", label,
                PlotFixtures.point(), PlotSource.MANUAL_PIN, null, Province.DAK_LAK, NOW);
        if (risk != null) {
            entry.recordGeoCheck(new ForestBaselineAssessment("v1", risk == GeoRiskLevel.HIGH_RISK
                    ? List.of(new ForestOverlap("nf", ForestClass.NATURAL_FOREST)) : List.of()), NOW);
        }
        return entry;
    }

    private static PlotOnShape onCopiedShape(String plotId) {
        return new PlotOnShape(new RegistryEntryId(plotId), PlotShape.of(PlotFixtures.point()));
    }

    private static PlotReview review(String plotId, PlotReviewDecisionType decision) {
        PlotReview review = PlotReview.open(new PlotReviewId("r-" + plotId), new RegistryEntryId(plotId),
                PlotShape.of(PlotFixtures.point()), PlotReviewFindings.forestRisk(), NOW);
        if (decision != null) {
            review.decide(decision, "note", "operator-1", NOW);
        }
        return review;
    }

    @Test
    void plots_carryTheCopyAndTheLiveLabels_orderedByHouseholdLabel() {
        Listing listing = listing("listing-1", List.of(copy("p-b", "Ho B"), copy("p-a", "Ho A"), copy("p-c", "Ho C")));
        when(plotRegistryRepository.findAllById(any())).thenReturn(List.of(
                live("p-a", "Ho A renamed", GeoRiskLevel.HIGH_RISK), live("p-b", "Ho B", GeoRiskLevel.LOW_RISK),
                live("p-c", "Ho C", null)));
        when(plotReviewRepository.findLatestOn(any())).thenReturn(Map.of(
                onCopiedShape("p-a"), review("p-a", PlotReviewDecisionType.CONFIRM_RISK),
                onCopiedShape("p-b"), review("p-b", PlotReviewDecisionType.REQUEST_EVIDENCE)));

        List<ListingPlotSummary> plots = views.of(listing).plots();

        assertThat(plots).extracting(ListingPlotSummary::registryEntryId).containsExactly("p-a", "p-b", "p-c");
        // the label is the listing's copy, the risk and outcome are the registry's labels now
        assertThat(plots.get(0).householdLabel()).isEqualTo("Ho A");
        assertThat(plots.get(0).geoRiskLevel()).isEqualTo(GeoRiskLevel.HIGH_RISK);
        assertThat(plots.get(0).reviewOutcome()).isEqualTo(ReviewOutcome.RISK_CONFIRMED);
        assertThat(plots.get(1).reviewOutcome()).isEqualTo(ReviewOutcome.UNDER_REVIEW);
        assertThat(plots.get(2).reviewOutcome()).isNull();
        assertThat(plots.get(2).geoRiskLevel()).isNull();
        assertThat(plots.get(0).areaHectares()).isEqualByComparingTo("1.5");
        assertThat(plots.get(0).fieldPhotoVerified()).isFalse();
    }

    @Test
    void aPageOfListings_readsTheRegistryAndTheReviewsOnce() {
        List<ListingResponse> responses = views.of(List.of(listing("l-1", List.of(copy("p-a", "Ho A"))),
                listing("l-2", List.of(copy("p-b", "Ho B")))));

        assertThat(responses).hasSize(2);
        verify(plotRegistryRepository, times(1)).findAllById(any());
        verify(plotReviewRepository, times(1)).findLatestOn(any());
    }

    @Test
    void aPlotMissingFromTheRegistry_showsTheCopysVerificationLevel() {
        ListingPlot plot = new ListingPlot(new RegistryEntryId("p-x"), "Ho X", PlotFixtures.point(),
                VerificationLevel.CADASTRAL_BACKED);

        ListingPlotSummary summary = views.of(listing("l-1", List.of(plot))).plots().get(0);

        assertThat(summary.verificationLevel()).isEqualTo(VerificationLevel.CADASTRAL_BACKED);
    }

    // D113: the outcome shown with a listing is the one decided on the shape it copied, whatever the plot is now
    @Test
    void theReviewIsLookedUpOnTheShapeTheListingCopied() {
        PlotGeometry movedPin = PlotGeometries.point(108.06, 12.67, new BigDecimal("1.5"));
        PlotRegistryEntry moved = PlotRegistryEntry.register(new RegistryEntryId("p-a"), "seller-1", "Ho A",
                movedPin, PlotSource.MANUAL_PIN, null, Province.DAK_LAK, NOW);
        when(plotRegistryRepository.findAllById(any())).thenReturn(List.of(moved));

        views.of(listing("l-1", List.of(copy("p-a", "Ho A"))));

        verify(plotReviewRepository).findLatestOn(Set.of(onCopiedShape("p-a")));
    }
}
