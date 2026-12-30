package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ReputationViewer;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GetListingUseCaseImpl implements GetListingUseCase {
    private final ListingRepository listingRepository;
    private final ListingViews listingViews;
    private final ListingSearchItems searchItems;

    @Override
    public ListingResponse execute(String listingId, ListingCaller caller) {
        ReputationViewer viewer = ReputationViewer.of(caller);
        Listing listing = listingRepository.findById(new ListingId(listingId))
                .orElseThrow(() -> new ListingNotFoundException(listingId));
        boolean staffOrOwner = viewer != null
                && (viewer.isOperator() || viewer.userId().equals(listing.getSellerId()));
        if (listing.isSuspended() && !staffOrOwner) {
            // D158: hidden from everyone but its seller and OPERATOR
            throw new ListingNotFoundException(listingId);
        }
        ListingResponse response = searchItems.markSaved(List.of(listingViews.of(listing)), viewer).get(0);
        return staffOrOwner ? response.withSuspension(listing) : response;
    }
}
