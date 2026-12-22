package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.SavedListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * saveListing (#901, answer Q2): per buyer account. Saving is a set membership, so a repeat (same Idempotency-Key or
 * not) changes nothing and answers 204 again; the key is required but needs no store.
 */
@Service
@RequiredArgsConstructor
public class SaveListingUseCaseImpl implements SaveListingUseCase {

    private final ListingRepository listingRepository;
    private final SavedListingRepository savedListingRepository;
    private final Clock clock;

    @Override
    public void execute(String buyerId, String listingId, String idempotencyKey) {
        ListingRequests.requireIdempotencyKey(idempotencyKey);
        ListingId id = new ListingId(listingId);
        Listing listing = listingRepository.findById(id).orElseThrow(() -> new ListingNotFoundException(listingId));
        // D158: a suspended listing is hidden from everyone but its seller and OPERATOR, so a buyer cannot save it
        if (listing.isSuspended()) {
            throw new ListingNotFoundException(listingId);
        }
        savedListingRepository.save(buyerId, id, clock.instant());
    }
}
