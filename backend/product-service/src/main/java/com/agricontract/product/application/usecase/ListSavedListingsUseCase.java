package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.domain.repository.PageQuery;

/** listSavedListings (#901): the buyer's saved listings, newest save first; a closed one stays with its status. */
public interface ListSavedListingsUseCase {
    ListingSearchResult execute(ListingCaller buyer, PageQuery page);
}
