package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingOwnerResponse;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * getListingOwnerInternal (D150): the seller organization of a listing in any status, closed included, for
 * conversation-service. A legacy listing with no organization answers 404 like a missing one: the contract requires
 * sellerOrganizationId, and conversation-service must refuse a listing it cannot place in an organization.
 */
@Service
@RequiredArgsConstructor
public class GetListingOwnerUseCaseImpl implements GetListingOwnerUseCase {

    private final ListingRepository listingRepository;

    @Override
    public ListingOwnerResponse execute(String listingId) {
        Listing listing = listingRepository.findById(new ListingId(listingId))
                .filter(found -> found.getSellerOrganization() != null)
                .orElseThrow(() -> new ListingNotFoundException(listingId));
        return new ListingOwnerResponse(listing.getListingId().value(),
                listing.getSellerOrganization().organizationId());
    }
}
