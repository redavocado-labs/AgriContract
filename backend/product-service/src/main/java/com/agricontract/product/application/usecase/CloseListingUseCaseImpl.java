package com.agricontract.product.application.usecase;

import com.agricontract.product.application.usecase.ListingStatusChanges.Operation;
import com.agricontract.product.domain.model.Listing;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * closeListing (#901): CLOSED with SELLER_CLOSED; new reservations are refused, existing offers and contracts keep
 * theirs. No trading-eligibility check: a seller can always stop selling.
 */
@Service
@RequiredArgsConstructor
public class CloseListingUseCaseImpl implements CloseListingUseCase {

    private final ListingStatusChanges statusChanges;

    @Override
    public void execute(String sellerId, String listingId, String idempotencyKey) {
        statusChanges.apply(sellerId, listingId, idempotencyKey, Operation.CLOSE, Listing::closeBySeller);
    }
}
