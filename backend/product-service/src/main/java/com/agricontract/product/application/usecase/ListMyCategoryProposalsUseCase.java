package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;

import java.util.List;

public interface ListMyCategoryProposalsUseCase {
    List<CategoryDetail> execute(String sellerId);
}
