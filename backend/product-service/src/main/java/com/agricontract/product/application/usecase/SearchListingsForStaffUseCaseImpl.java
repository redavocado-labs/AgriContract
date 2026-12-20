package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.StaffListingRow;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.StaffListingFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SearchListingsForStaffUseCaseImpl implements SearchListingsForStaffUseCase {

    private final ListingRepository listingRepository;

    @Override
    public PagedResult<StaffListingRow> execute(StaffListingFilter filter, PageQuery page) {
        long total = listingRepository.countForStaff(filter);
        return new PagedResult<>(listingRepository.findForStaff(filter, page).stream().map(StaffListingRow::from)
                .toList(), total, (int) Math.ceil((double) total / page.size()));
    }
}
