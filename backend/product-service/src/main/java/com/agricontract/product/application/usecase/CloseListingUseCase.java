package com.agricontract.product.application.usecase;

/** closeListing (#901): the owning seller stops new offers; idempotent. */
public interface CloseListingUseCase {
    void execute(String sellerId, String listingId, String idempotencyKey);
}
