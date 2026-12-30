package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ProductJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductJpaRepository extends JpaRepository<ProductJpaEntity, Long> {
    Optional<ProductJpaEntity> findByProductId(String productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ProductJpaEntity p WHERE p.productId = :productId")
    Optional<ProductJpaEntity> lockByProductId(@Param("productId") String productId);

    List<ProductJpaEntity> findByProductIdIn(Collection<String> productIds);

    // productCount of the category lists (#901): products per category, only the categories asked for
    @Query("select p.categoryId, count(p) from ProductJpaEntity p where p.categoryId in :categoryIds group by p.categoryId")
    List<Object[]> countByCategoryIds(@Param("categoryIds") Collection<String> categoryIds);
}
