package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.ListingStatus;

import java.util.List;
import java.util.Map;

/**
 * MyPlotDetail (supplementary-services-api.yaml, getMyPlot, #901): the seller's plot, its GeoJSON geometry
 * (WGS84 long-lat) and the listings that use it. geoCheck and nextAction are planned and not sent yet.
 */
public record MyPlotDetail(PlotRegistryItem item, Map<String, Object> geoJson, List<PlotListing> listings) {

    public record PlotListing(String listingId, String productName, ListingStatus status) {
    }
}
