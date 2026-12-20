package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.StaffListingRow;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.StaffListingFilter;

/** searchListingsForStaff (#901): every listing, any status, newest first. */
public interface SearchListingsForStaffUseCase {
    PagedResult<StaffListingRow> execute(StaffListingFilter filter, PageQuery page);
}
