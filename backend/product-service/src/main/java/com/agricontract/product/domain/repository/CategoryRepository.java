package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.CategoryId;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository {
    Category save(Category category);

    Optional<Category> findById(CategoryId categoryId);

    /** The category with its createdAt and productCount, as the category lists show it (#901). */
    Optional<CategoryListing> findListingById(CategoryId categoryId);

    Optional<Category> findByNormalizedName(String normalizedName);

    /** APPROVED categories only, ordered by name. */
    List<Category> findAllApprovedOrderByName();

    /** The categories this user proposed, any status, newest first (listMyCategoryProposals, #901). */
    List<CategoryListing> findProposedBy(String userId);

    /**
     * listCategoriesForReview (#901): {@code status} null = every status; {@code nameContains} null = any name
     * (case-insensitive). Oldest first when the status is PENDING, otherwise by name.
     */
    List<CategoryListing> findForReview(CategoryStatus status, String nameContains, PageQuery page);

    long countForReview(CategoryStatus status, String nameContains);
}
