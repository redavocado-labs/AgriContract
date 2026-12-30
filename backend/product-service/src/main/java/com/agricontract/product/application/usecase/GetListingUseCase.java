package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ListingResponse;

public interface GetListingUseCase {

    default ListingResponse execute(String listingId) {
        return execute(listingId, null);
    }

    /** @param caller the signed-in caller, null when anonymous; a BUYER also gets {@code saved} (#901) */
    ListingResponse execute(String listingId, ListingCaller caller);
}
