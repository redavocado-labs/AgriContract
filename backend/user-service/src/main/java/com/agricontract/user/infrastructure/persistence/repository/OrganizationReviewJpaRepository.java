package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationReviewJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrganizationReviewJpaRepository extends JpaRepository<OrganizationReviewJpaEntity, String> {

    Optional<OrganizationReviewJpaEntity> findByApplicationId(String applicationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OrganizationReviewJpaEntity r where r.reviewId = :id")
    Optional<OrganizationReviewJpaEntity> findByIdForUpdate(@Param("id") String reviewId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OrganizationReviewJpaEntity r where r.makerOperatorId = :maker and r.stage = :stage"
            + " order by r.reviewId")
    List<OrganizationReviewJpaEntity> findByMakerAndStageForUpdate(@Param("maker") String makerOperatorId,
                                                                    @Param("stage") OrganizationReviewStage stage);

    boolean existsByKindAndExistingOrganizationIdAndStageNotIn(OrganizationReviewKind kind, String organizationId,
                                                                java.util.Collection<OrganizationReviewStage> stages);

    @Query("select r from OrganizationReviewJpaEntity r where (:kind is null or r.kind = :kind)"
            + " and (:stage is null or r.stage = :stage) order by r.createdAt asc, r.reviewId asc")
    Page<OrganizationReviewJpaEntity> queue(@Param("kind") OrganizationReviewKind kind,
                                            @Param("stage") OrganizationReviewStage stage, Pageable pageable);
}
