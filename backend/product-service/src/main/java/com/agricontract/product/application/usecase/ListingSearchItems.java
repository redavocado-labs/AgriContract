package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ListingSearchItem;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.ReputationLookup;
import com.agricontract.product.application.dto.ReputationStatus;
import com.agricontract.product.application.dto.ReputationViewer;
import com.agricontract.product.application.dto.SellerReputation;
import com.agricontract.product.application.port.SellerReputationPort;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.SavedListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A ListingSearchPage from a page of listings (searchListings, listSavedListings): seller reputation from the
 * reputation-service public summary (reputation design §6.2) for a signed-in viewer, and {@code saved} for a BUYER
 * (#901). A seller whose summary could not be read is kept, not dropped: an outage degrades the filter, it never
 * fails or empties the page.
 */
@Component
@RequiredArgsConstructor
class ListingSearchItems {

    private final SellerReputationPort sellerReputationPort;
    private final SavedListingRepository savedListingRepository;
    private final ListingViews listingViews;

    ListingSearchResult page(List<Listing> listings, long total, PageQuery page, ReputationViewer viewer,
                             Integer minSellerScore) {
        int totalPages = (int) Math.ceil((double) total / page.size());
        List<ListingResponse> responses = markSaved(listingViews.of(listings), viewer);

        if (viewer == null) {
            List<ListingSearchItem> items = responses.stream()
                    .map(response -> new ListingSearchItem(response, null)).toList();
            return new ListingSearchResult(new PagedResult<>(items, total, totalPages),
                    ReputationStatus.SIGN_IN_REQUIRED);
        }

        Set<String> sellerIds = new LinkedHashSet<>();
        listings.forEach(listing -> sellerIds.add(listing.getSellerId()));
        ReputationLookup lookup = sellerIds.isEmpty()
                ? new ReputationLookup(Map.of(), true)
                : sellerReputationPort.lookup(sellerIds);

        List<ListingSearchItem> items = responses.stream()
                .map(response -> new ListingSearchItem(response, lookup.bySeller().get(response.sellerId())))
                .filter(item -> passes(item.sellerReputation(), minSellerScore))
                .toList();
        ReputationStatus status = lookup.complete() ? ReputationStatus.AVAILABLE : ReputationStatus.UNAVAILABLE;
        return new ListingSearchResult(new PagedResult<>(items, total, totalPages), status);
    }

    /** {@code saved} on each response for a BUYER viewer; unchanged (left out) for anyone else. */
    List<ListingResponse> markSaved(List<ListingResponse> responses, ReputationViewer viewer) {
        if (viewer == null || !viewer.isBuyer() || responses.isEmpty()) {
            return responses;
        }
        Set<ListingId> saved = savedListingRepository.savedAmong(viewer.userId(),
                responses.stream().map(r -> new ListingId(r.listingId())).toList());
        return responses.stream()
                .map(r -> r.toBuilder().saved(saved.contains(new ListingId(r.listingId()))).build())
                .toList();
    }

    // Unknown (read failed) and unrated (no history yet) sellers pass: a new seller is not penalized for being new.
    private static boolean passes(SellerReputation reputation, Integer minSellerScore) {
        return minSellerScore == null || reputation == null || reputation.score() == null
                || reputation.score() >= minSellerScore;
    }
}
