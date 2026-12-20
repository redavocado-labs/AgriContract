package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.ReputationViewer;
import com.agricontract.product.domain.repository.PageQuery;

/** listSavedListings (#901): the buyer's saved listings, newest save first; a closed one stays with its status. */
public interface ListSavedListingsUseCase {
    ListingSearchResult execute(ReputationViewer buyer, PageQuery page);
}
