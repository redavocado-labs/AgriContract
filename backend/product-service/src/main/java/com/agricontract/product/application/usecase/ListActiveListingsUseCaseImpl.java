package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingSearchQuery;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.ReputationViewer;
import com.agricontract.product.common.exception.ReputationSignInRequiredException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ListingSearchFilter;
import com.agricontract.product.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Active listing search with seller reputation from the reputation-service public summary (reputation design §6.2).
 * The filter runs on the page read from the database. A seller whose summary could not be read is kept, not
 * dropped: an outage degrades the filter, it never fails or empties the search.
 */
@Service
@RequiredArgsConstructor
public class ListActiveListingsUseCaseImpl implements ListActiveListingsUseCase {
    private final ListingRepository listingRepository;
    private final ListingSearchItems searchItems;

    @Override
    public ListingSearchResult execute(ListingSearchQuery query) {
        ReputationViewer viewer = ReputationViewer.of(query.caller());
        if (viewer == null && query.minSellerScore() != null) {
            throw new ReputationSignInRequiredException();
        }
        PageQuery page = query.page();
        ListingSearchFilter filter = query.filter();
        List<Listing> listings = listingRepository.searchOpen(filter, page);
        long total = listingRepository.countOpen(filter);
        return searchItems.page(listings, total, page, viewer, query.minSellerScore())
                .withFacets(listingRepository.facetsOfOpen(filter));
    }
}
