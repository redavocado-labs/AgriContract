package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ProductDomainEventJpaRepository extends JpaRepository<ProductDomainEventJpaEntity, Long> {
    // #987: one batch in insertion order, locked for the caller's transaction; rows another poller holds are skipped.
    @Query(value = """
            SELECT * FROM product_domain_events
            WHERE status = 'PENDING' ORDER BY id LIMIT :limit
            FOR UPDATE SKIP LOCKED""", nativeQuery = true)
    List<ProductDomainEventJpaEntity> lockPendingBatch(@Param("limit") int limit);

    boolean existsByEventId(String eventId);

    long countByStatusAndCreatedAtBefore(ProductDomainEventJpaEntity.Status status, LocalDateTime threshold);
}
