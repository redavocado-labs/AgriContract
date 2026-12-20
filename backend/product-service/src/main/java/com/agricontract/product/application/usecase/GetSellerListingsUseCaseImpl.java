package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.SellerListingPage;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ReservationRepository;
import com.agricontract.product.domain.repository.SellerListingFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class GetSellerListingsUseCaseImpl implements GetSellerListingsUseCase {

    private final ListingRepository listingRepository;
    private final ReservationRepository reservationRepository;
    private final ListingViews listingViews;

    @Override
    public SellerListingPage execute(String sellerId, SellerListingFilter filter, PageQuery page) {
        List<Listing> listings = listingRepository.findBySeller(sellerId, filter, page);
        // reservedOffers: the owner sees how many offers still hold a reservation (#901)
        Map<ListingId, Long> openOffers = reservationRepository.countOpenByListing(
                listings.stream().map(Listing::getListingId).toList());
        List<ListingResponse> views = listingViews.of(listings);
        List<ListingResponse> content = new ArrayList<>(views.size());
        for (int i = 0; i < listings.size(); i++) {
            content.add(views.get(i).withSuspension(listings.get(i)).toBuilder()
                    .reservedOffers(openOffers.getOrDefault(listings.get(i).getListingId(), 0L).intValue())
                    .build());
        }
        long total = listingRepository.countBySeller(sellerId, filter);
        return SellerListingPage.of(listingRepository.countBySellerPerStatus(sellerId, filter.nameContains()),
                new PagedResult<>(content, total, (int) Math.ceil((double) total / page.size())), page);
    }
}
