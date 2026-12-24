package com.agricontract.product.application.usecase;

import com.agricontract.product.application.usecase.ListingStatusChanges.Operation;
import com.agricontract.product.domain.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * reopenListing (#901 Q1): only from CLOSED with SELLER_CLOSED and quantityAvailable > 0, else 409
 * LISTING_STATE_CONFLICT. The status is recomputed as updateListing does (design §8b.1, D48). The listing becomes
 * sellable again, so the seller and their organization must be eligible to trade, as for updateListing.
 */
@Service
@RequiredArgsConstructor
public class ReopenListingUseCaseImpl implements ReopenListingUseCase {

    private final ListingStatusChanges statusChanges;
    private final ReservationRepository reservationRepository;
    private final SellerTradingGate tradingGate;

    @Override
    public void execute(String sellerId, String listingId, String idempotencyKey) {
        tradingGate.assertEligible(sellerId);
        statusChanges.apply(sellerId, listingId, idempotencyKey, Operation.REOPEN, listing -> {
            listing.reopen(reservationRepository.sumUnreleasedQuantity(listing.getListingId()));
            return true;
        });
    }
}
