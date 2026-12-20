package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.MyPlotDetail;
import com.agricontract.product.application.dto.PlotRegistryItem;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository.PlotOnShape;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import com.agricontract.product.domain.service.PlotGeometries;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// getMyPlot (#901): the item as listMyPlots shows it, the geometry, the listings that use the plot, geoCheck and
// nextAction.
@Service
@RequiredArgsConstructor
public class GetMyPlotUseCaseImpl implements GetMyPlotUseCase {

    private final SellerPlots sellerPlots;
    private final PlotReviewRepository plotReviewRepository;
    private final ListingRepository listingRepository;

    @Override
    public MyPlotDetail execute(String sellerId, String registryEntryId) {
        PlotRegistryEntry plot = sellerPlots.own(sellerId, registryEntryId);
        PlotOnShape shape = ListMyPlotsUseCaseImpl.currentShape(plot);
        // D113: only a review opened on the plot's current shape is shown next to it
        PlotReview review = plotReviewRepository.findLatestOn(List.of(shape)).get(shape);
        List<MyPlotDetail.PlotListing> listings = listingRepository.findUsingPlot(plot.getRegistryEntryId()).stream()
                .map(l -> new MyPlotDetail.PlotListing(l.getListingId().value(), l.getProductName(), l.getStatus()))
                .toList();
        return MyPlotDetail.of(plot, PlotRegistryItem.from(plot, review),
                PlotGeometries.toGeoJson(plot.getGeometry()), listings);
    }
}
