package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;
import com.agricontract.product.common.exception.CategoryNotFoundException;
import com.agricontract.product.common.exception.DuplicateCategoryException;
import com.agricontract.product.common.util.TextNormalizer;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RenameCategoryUseCaseImpl implements RenameCategoryUseCase {

    private final CategoryRepository categoryRepository;

    @Override
    public CategoryDetail execute(String categoryId, String name) {
        CategoryId id = new CategoryId(categoryId);
        Category category = categoryRepository.findById(id).orElseThrow(() -> new CategoryNotFoundException(categoryId));
        String normalizedName = TextNormalizer.normalize(name);
        // names stay unique across every status, archived included (D157); the category's own name is no conflict
        categoryRepository.findByNormalizedName(normalizedName)
                .filter(other -> !other.getCategoryId().equals(id))
                .ifPresent(other -> {
                    throw new DuplicateCategoryException(name);
                });
        category.rename(name.strip(), normalizedName);
        // a concurrent rename or propose to the same name trips uq_categories_normalized_name: DuplicateCategoryException
        categoryRepository.save(category);
        return CategoryDetail.from(categoryRepository.findListingById(id).orElseThrow());
    }
}
