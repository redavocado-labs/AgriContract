package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.SellerListingPage;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.SellerListingFilter;

/** listSellerListings: the calling seller's own listings, every status (#901: q, status, sort, statusCounts). */
public interface GetSellerListingsUseCase {
    SellerListingPage execute(String sellerId, SellerListingFilter filter, PageQuery page);
}
