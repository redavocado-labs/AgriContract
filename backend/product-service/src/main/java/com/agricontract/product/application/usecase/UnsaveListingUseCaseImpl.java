package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.SavedListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** unsaveListing (#901): idempotent like saveListing; an unknown listing is 404. */
@Service
@RequiredArgsConstructor
public class UnsaveListingUseCaseImpl implements UnsaveListingUseCase {

    private final ListingRepository listingRepository;
    private final SavedListingRepository savedListingRepository;

    @Override
    public void execute(String buyerId, String listingId, String idempotencyKey) {
        ListingRequests.requireIdempotencyKey(idempotencyKey);
        ListingId id = new ListingId(listingId);
        listingRepository.findById(id).orElseThrow(() -> new ListingNotFoundException(listingId));
        savedListingRepository.remove(buyerId, id);
    }
}
