package com.agricontract.product.application.usecase;

/** saveListing (#901): idempotent, a listing saved twice stays saved once. */
public interface SaveListingUseCase {
    void execute(String buyerId, String listingId, String idempotencyKey);
}
