package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ProductJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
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

    // listMyProducts (#747); pattern is a lower-case LIKE pattern with ! as the escape character
    @Query("""
            select p from ProductJpaEntity p
            where (p.sellerOrganizationId = :organizationId
                   or (p.sellerOrganizationId is null and p.createdBy = :userId))
              and (:pattern is null or lower(p.name) like :pattern escape '!')
            order by p.createdAt desc, p.id desc
            """)
    List<ProductJpaEntity> findOwned(@Param("organizationId") String organizationId, @Param("userId") String userId,
                                     @Param("pattern") String pattern, Pageable pageable);

    @Query("""
            select count(p) from ProductJpaEntity p
            where (p.sellerOrganizationId = :organizationId
                   or (p.sellerOrganizationId is null and p.createdBy = :userId))
              and (:pattern is null or lower(p.name) like :pattern escape '!')
            """)
    long countOwned(@Param("organizationId") String organizationId, @Param("userId") String userId,
                    @Param("pattern") String pattern);

    // productCount of the category lists (#901): products per category, only the categories asked for
    @Query("select p.categoryId, count(p) from ProductJpaEntity p where p.categoryId in :categoryIds group by p.categoryId")
    List<Object[]> countByCategoryIds(@Param("categoryIds") Collection<String> categoryIds);
}
