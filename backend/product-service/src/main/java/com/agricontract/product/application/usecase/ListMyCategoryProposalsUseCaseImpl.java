package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;
import com.agricontract.product.domain.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// listMyCategoryProposals (#901, #747): the caller's own proposals, any status, newest first, not paged.
@Service
@RequiredArgsConstructor
public class ListMyCategoryProposalsUseCaseImpl implements ListMyCategoryProposalsUseCase {

    private final CategoryRepository categoryRepository;

    @Override
    public List<CategoryDetail> execute(String sellerId) {
        return categoryRepository.findProposedBy(sellerId).stream().map(CategoryDetail::from).toList();
    }
}
