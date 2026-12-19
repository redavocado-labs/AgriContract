package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.PlotReviewReason;
import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import com.agricontract.product.infrastructure.persistence.entity.PlotReviewJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlotReviewJpaRepository extends JpaRepository<PlotReviewJpaEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM PlotReviewJpaEntity r WHERE r.reviewId = :reviewId")
    Optional<PlotReviewJpaEntity> lockByReviewId(@Param("reviewId") String reviewId);

    Optional<PlotReviewJpaEntity> findFirstByRegistryEntryIdAndStatusIn(String registryEntryId,
                                                                         Collection<PlotReviewStatus> statuses);

    @Query("""
            SELECT r.reviewId FROM PlotReviewJpaEntity r
            WHERE r.status IN :statuses
              AND (:reason IS NULL OR :reason MEMBER OF r.reasons)
            ORDER BY r.openedAt ASC, r.reviewId ASC
            """)
    List<String> findIdsByStatusOldestFirst(@Param("statuses") Collection<PlotReviewStatus> statuses,
                                            @Param("reason") PlotReviewReason reason, Pageable pageable);

    @Query("""
            SELECT COUNT(r) FROM PlotReviewJpaEntity r
            WHERE r.status IN :statuses
              AND (:reason IS NULL OR :reason MEMBER OF r.reasons)
            """)
    long countByStatus(@Param("statuses") Collection<PlotReviewStatus> statuses,
                       @Param("reason") PlotReviewReason reason);

    List<PlotReviewJpaEntity> findByRegistryEntryIdIn(Collection<String> registryEntryIds);
}
