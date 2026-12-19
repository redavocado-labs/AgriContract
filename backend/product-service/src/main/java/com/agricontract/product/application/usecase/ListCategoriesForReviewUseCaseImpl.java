package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;
import com.agricontract.product.application.dto.CategoryPage;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// listCategoriesForReview (#901): the OPERATOR queue (PENDING, oldest first) and catalog (any status, by name).
@Service
@RequiredArgsConstructor
public class ListCategoriesForReviewUseCaseImpl implements ListCategoriesForReviewUseCase {

    private final CategoryRepository categoryRepository;

    @Override
    public CategoryPage execute(CategoryStatus status, String q, PageQuery page) {
        List<CategoryDetail> content = categoryRepository.findForReview(status, q, page).stream()
                .map(CategoryDetail::from).toList();
        long total = categoryRepository.countForReview(status, q);
        return new CategoryPage(content, page.page(), page.size(), total, (int) ((total + page.size() - 1) / page.size()));
    }
}
