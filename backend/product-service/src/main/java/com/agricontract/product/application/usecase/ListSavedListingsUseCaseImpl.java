package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.ReputationViewer;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ListSavedListingsUseCaseImpl implements ListSavedListingsUseCase {

    private final ListingRepository listingRepository;
    private final ListingSearchItems searchItems;

    @Override
    public ListingSearchResult execute(ListingCaller buyer, PageQuery page) {
        return searchItems.page(listingRepository.findSavedBy(buyer.userId(), page),
                listingRepository.countSavedBy(buyer.userId()), page, ReputationViewer.of(buyer), null);
    }
}
