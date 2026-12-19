package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.OverlappingPlotView;
import com.agricontract.product.application.dto.PlotFileRow;
import com.agricontract.product.application.dto.PlotGeometryView;
import com.agricontract.product.application.dto.PlotReviewDecisionView;
import com.agricontract.product.application.dto.PlotReviewDetail;
import com.agricontract.product.application.dto.PlotReviewItem;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotOverlap;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotFileRepository;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the UC12 responses from reviews and the plots they name, with one registry read per response. */
@Component
@RequiredArgsConstructor
class PlotReviewViews {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotFileRepository plotFileRepository;

    List<PlotReviewItem> items(List<PlotReview> reviews) {
        Map<RegistryEntryId, PlotRegistryEntry> plots =
                load(reviews.stream().map(PlotReview::getRegistryEntryId).toList());
        return reviews.stream().map(review -> item(review, plotOf(review, plots))).toList();
    }

    PlotReviewDetail detail(PlotReview review) {
        Set<RegistryEntryId> ids = new HashSet<>();
        ids.add(review.getRegistryEntryId());
        review.getOverlaps().forEach(o -> ids.add(o.otherRegistryEntryId()));
        Map<RegistryEntryId, PlotRegistryEntry> plots = load(ids);
        PlotRegistryEntry plot = plotOf(review, plots);

        List<OverlappingPlotView> overlapping = new ArrayList<>();
        for (PlotOverlap overlap : review.getOverlaps()) {
            PlotRegistryEntry other = plots.get(overlap.otherRegistryEntryId());
            if (other != null) {
                overlapping.add(OverlappingPlotView.of(PlotGeometryView.from(other), overlap.overlapPercent()));
            }
        }
        PlotReviewItem item = item(review, plot);
        return new PlotReviewDetail(item.reviewId(), item.registryEntryId(), item.sellerId(), item.householdLabel(),
                item.status(), item.reasons(), item.overlapPercent(), item.openedAt(), PlotGeometryView.from(plot),
                overlapping, plot.getGeoRiskLevel(), plot.getVerificationLevel(), plot.getCadastralExtractFileId(),
                plot.getFieldPhotoVerifiedAt(),
                review.getDecisions().stream().map(PlotReviewDecisionView::from).toList(),
                plotFileRepository.findByPlotNewestFirst(plot.getRegistryEntryId()).stream()
                        .map(PlotFileRow::from).toList());
    }

    private static PlotReviewItem item(PlotReview review, PlotRegistryEntry plot) {
        return new PlotReviewItem(review.getReviewId().value(), review.getRegistryEntryId().value(),
                plot.getSellerId(), plot.getHouseholdLabel(), review.getStatus(),
                review.getReasons().stream().sorted().toList(), review.largestOverlapPercent().orElse(null),
                review.getOpenedAt());
    }

    private Map<RegistryEntryId, PlotRegistryEntry> load(Collection<RegistryEntryId> ids) {
        return plotRegistryRepository.findAllById(Set.copyOf(ids)).stream()
                .collect(Collectors.toMap(PlotRegistryEntry::getRegistryEntryId, Function.identity()));
    }

    // a review always names a stored plot (foreign key), so a miss is a broken invariant, not a 404
    private static PlotRegistryEntry plotOf(PlotReview review, Map<RegistryEntryId, PlotRegistryEntry> plots) {
        PlotRegistryEntry plot = plots.get(review.getRegistryEntryId());
        if (plot == null) {
            throw new IllegalStateException("Plot " + review.getRegistryEntryId().value() + " of review "
                    + review.getReviewId().value() + " not found");
        }
        return plot;
    }
}
