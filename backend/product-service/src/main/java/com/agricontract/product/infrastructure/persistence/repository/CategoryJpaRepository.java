package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.infrastructure.persistence.entity.CategoryJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CategoryJpaRepository extends JpaRepository<CategoryJpaEntity, Long> {
    Optional<CategoryJpaEntity> findByCategoryId(String categoryId);

    List<CategoryJpaEntity> findByCategoryIdIn(Collection<String> categoryIds);

    Optional<CategoryJpaEntity> findByNormalizedName(String normalizedName);

    List<CategoryJpaEntity> findByStatusOrderByNameAscCategoryIdAsc(CategoryStatus status);

    List<CategoryJpaEntity> findByProposedByOrderByCreatedAtDescCategoryIdDesc(String proposedBy);

    // listCategoriesForReview (#901), ordered by the Pageable's sort; namePattern is a lower-case LIKE pattern with ! as the escape character
    @Query("""
            select c from CategoryJpaEntity c
            where (:status is null or c.status = :status)
              and (:namePattern is null or lower(c.name) like :namePattern escape '!')
            """)
    List<CategoryJpaEntity> findForReview(@Param("status") CategoryStatus status,
                                          @Param("namePattern") String namePattern, Pageable pageable);

    @Query("""
            select count(c) from CategoryJpaEntity c
            where (:status is null or c.status = :status)
              and (:namePattern is null or lower(c.name) like :namePattern escape '!')
            """)
    long countForReview(@Param("status") CategoryStatus status, @Param("namePattern") String namePattern);
}
