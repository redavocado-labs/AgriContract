package com.agricontract.product.application.usecase;

import com.agricontract.product.common.exception.CategoryNotApprovedException;
import com.agricontract.product.common.exception.CategoryNotFoundException;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The category a seller may put a product in, shared by createProduct and updateProduct. */
@Component
@RequiredArgsConstructor
class ProductCategories {

    private final CategoryRepository categoryRepository;

    // Phase 2 creates coffee products only (design §1, matrix 22); a category approved before commodity existed is out
    void requireApprovedCoffee(String categoryId) {
        Category category = categoryRepository.findById(new CategoryId(categoryId))
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
        if (category.getStatus() != CategoryStatus.APPROVED) {
            throw new CategoryNotApprovedException(categoryId);
        }
        if (!category.isApprovedCoffee()) {
            throw new IllegalArgumentException("Category " + categoryId + " is not a COFFEE category; Phase 2 accepts coffee only");
        }
    }
}
