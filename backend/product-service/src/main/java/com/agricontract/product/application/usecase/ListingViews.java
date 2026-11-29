package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingPlotSummary;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.ListingPlot;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds ListingResponse with its {@code plots} (D104): one registry read and one review read for all listings of a
 * response, however many there are.
 */
@Component
@RequiredArgsConstructor
class ListingViews {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRepository plotReviewRepository;

    ListingResponse of(Listing listing) {
        return of(List.of(listing)).get(0);
    }

    List<ListingResponse> of(List<Listing> listings) {
        Set<RegistryEntryId> ids = listings.stream().flatMap(l -> l.getPlots().stream())
                .map(ListingPlot::sourceRegistryEntryId).collect(Collectors.toSet());
        Map<RegistryEntryId, PlotRegistryEntry> live = ids.isEmpty() ? Map.of()
                : plotRegistryRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(PlotRegistryEntry::getRegistryEntryId, Function.identity()));
        Map<RegistryEntryId, PlotReview> reviews = ids.isEmpty() ? Map.of() : plotReviewRepository.findLatestFor(ids);
        return listings.stream().map(listing -> ListingResponse.from(listing, listing.getPlots().stream()
                        .map(p -> ListingPlotSummary.of(p, live.get(p.sourceRegistryEntryId()),
                                reviews.get(p.sourceRegistryEntryId())))
                        .sorted(Comparator.comparing(ListingPlotSummary::householdLabel)
                                .thenComparing(ListingPlotSummary::registryEntryId))
                        .toList()))
                .toList();
    }
}
