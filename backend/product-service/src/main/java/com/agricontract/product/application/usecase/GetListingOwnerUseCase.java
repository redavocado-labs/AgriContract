package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingOwnerResponse;

public interface GetListingOwnerUseCase {
    ListingOwnerResponse execute(String listingId);
}
