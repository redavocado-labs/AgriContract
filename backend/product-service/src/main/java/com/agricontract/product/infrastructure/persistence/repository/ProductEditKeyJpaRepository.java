package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ProductEditKeyJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProductEditKeyJpaRepository extends JpaRepository<ProductEditKeyJpaEntity, Long> {
    Optional<ProductEditKeyJpaEntity> findBySellerIdAndIdempotencyKey(String sellerId, String idempotencyKey);
}
