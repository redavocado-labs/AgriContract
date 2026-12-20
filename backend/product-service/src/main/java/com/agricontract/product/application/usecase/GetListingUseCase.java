package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ReputationViewer;

public interface GetListingUseCase {

    default ListingResponse execute(String listingId) {
        return execute(listingId, null);
    }

    /** @param viewer the signed-in caller, null when anonymous; a BUYER also gets {@code saved} (#901) */
    ListingResponse execute(String listingId, ReputationViewer viewer);
}
