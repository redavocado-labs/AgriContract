package com.agricontract.product.application.usecase;

import com.agricontract.product.domain.model.vo.ListingModerationAction;

/**
 * suspendListing and unsuspendListing (D158). A repeat with the same OPERATOR and Idempotency-Key changes nothing and
 * answers 204 again; the same key for another listing, action or reason is 409 IDEMPOTENCY_KEY_REUSED.
 */
public interface ModerateListingUseCase {
    void execute(String operatorId, String listingId, String idempotencyKey, ListingModerationAction action,
                 String reason);
}
