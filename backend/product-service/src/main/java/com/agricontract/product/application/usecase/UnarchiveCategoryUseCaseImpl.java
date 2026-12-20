package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;
import com.agricontract.product.common.exception.CategoryNotFoundException;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UnarchiveCategoryUseCaseImpl implements UnarchiveCategoryUseCase {

    private final CategoryRepository categoryRepository;

    @Override
    public CategoryDetail execute(String categoryId) {
        CategoryId id = new CategoryId(categoryId);
        Category category = categoryRepository.findById(id).orElseThrow(() -> new CategoryNotFoundException(categoryId));
        category.unarchive();
        categoryRepository.save(category);
        return CategoryDetail.from(categoryRepository.findListingById(id).orElseThrow());
    }
}
