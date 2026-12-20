package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingPlotSummary;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ListingPlot;
import com.agricontract.product.domain.model.vo.PlotShape;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository.PlotOnShape;
import com.agricontract.product.domain.repository.ProductRepository;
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
    private final ProductRepository productRepository;

    ListingResponse of(Listing listing) {
        return of(List.of(listing)).get(0);
    }

    List<ListingResponse> of(List<Listing> listings) {
        Set<RegistryEntryId> ids = listings.stream().flatMap(l -> l.getPlots().stream())
                .map(ListingPlot::sourceRegistryEntryId).collect(Collectors.toSet());
        Map<RegistryEntryId, PlotRegistryEntry> live = ids.isEmpty() ? Map.of()
                : plotRegistryRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(PlotRegistryEntry::getRegistryEntryId, Function.identity()));
        // D113: the review opened on the shape this listing copied, not on the plot's shape now
        Map<PlotOnShape, PlotReview> reviews = ids.isEmpty() ? Map.of() : plotReviewRepository.findLatestOn(
                listings.stream().flatMap(l -> l.getPlots().stream()).map(ListingViews::copiedShape)
                        .collect(Collectors.toSet()));
        // #901 imageUrls: the product's images as they are now (cover first); the listing's coverImageUrl stays a snapshot
        Map<ProductId, List<String>> images = listings.isEmpty() ? Map.of() : productRepository.findAllById(
                        listings.stream().map(Listing::getProductId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Product::getProductId, Product::getImages, (a, b) -> a));
        return listings.stream().map(listing -> ListingResponse.from(listing, listing.getPlots().stream()
                        .map(p -> ListingPlotSummary.of(p, live.get(p.sourceRegistryEntryId()),
                                reviews.get(copiedShape(p))))
                        .sorted(Comparator.comparing(ListingPlotSummary::householdLabel)
                                .thenComparing(ListingPlotSummary::registryEntryId))
                        .toList()).toBuilder()
                        .imageUrls(images.containsKey(listing.getProductId())
                                ? List.copyOf(images.get(listing.getProductId())) : null)
                        .build())
                .toList();
    }

    private static PlotOnShape copiedShape(ListingPlot copy) {
        return new PlotOnShape(copy.sourceRegistryEntryId(), PlotShape.of(copy.geometry()));
    }
}
