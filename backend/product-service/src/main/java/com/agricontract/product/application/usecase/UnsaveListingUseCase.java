package com.agricontract.product.application.usecase;

/** unsaveListing (#901): idempotent, a listing that is not saved stays not saved. */
public interface UnsaveListingUseCase {
    void execute(String buyerId, String listingId, String idempotencyKey);
}
