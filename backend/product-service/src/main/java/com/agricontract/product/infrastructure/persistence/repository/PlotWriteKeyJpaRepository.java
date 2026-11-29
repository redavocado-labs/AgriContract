package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.PlotWriteKeyJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PlotWriteKeyJpaRepository extends JpaRepository<PlotWriteKeyJpaEntity, Long> {

    Optional<PlotWriteKeyJpaEntity> findBySellerIdAndIdempotencyKey(String sellerId, String idempotencyKey);
}
