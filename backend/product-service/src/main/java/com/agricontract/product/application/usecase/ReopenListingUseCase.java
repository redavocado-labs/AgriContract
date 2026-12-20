package com.agricontract.product.application.usecase;

/** reopenListing (#901 Q1): a seller-closed listing that still has quantity takes offers again. */
public interface ReopenListingUseCase {
    void execute(String sellerId, String listingId, String idempotencyKey);
}
