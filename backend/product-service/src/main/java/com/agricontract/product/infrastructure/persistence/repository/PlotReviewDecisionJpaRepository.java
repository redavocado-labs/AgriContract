package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.PlotReviewDecisionJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlotReviewDecisionJpaRepository extends JpaRepository<PlotReviewDecisionJpaEntity, Long> {

    Optional<PlotReviewDecisionJpaEntity> findByOperatorIdAndIdempotencyKey(String operatorId, String idempotencyKey);

    List<PlotReviewDecisionJpaEntity> findByReviewIdInOrderByDecidedAtAscDecisionIdAsc(Collection<String> reviewIds);
}
