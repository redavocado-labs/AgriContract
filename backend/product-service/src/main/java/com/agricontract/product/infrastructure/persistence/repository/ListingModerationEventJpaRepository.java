package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ListingModerationEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ListingModerationEventJpaRepository extends JpaRepository<ListingModerationEventJpaEntity, Long> {

    Optional<ListingModerationEventJpaEntity> findByActorIdAndIdempotencyKey(String actorId, String idempotencyKey);
}
