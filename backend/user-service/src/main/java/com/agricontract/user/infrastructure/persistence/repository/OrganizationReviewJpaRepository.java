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

    @Query(value = "SELECT EXISTS(SELECT 1 FROM organization_application_document d"
            + " JOIN organization_review r ON r.application_id = d.application_id"
            + " WHERE d.document_id = :documentId AND r.stage <> 'REJECTED')"
            + " OR EXISTS(SELECT 1 FROM organization_representative_change c"
            + " JOIN organization_review r ON r.review_id = c.review_id"
            + " WHERE JSON_CONTAINS(c.document_ids, JSON_QUOTE(:documentId)) AND r.stage <> 'REJECTED')"
            + " OR EXISTS(SELECT 1 FROM organization_authorization a"
            + " WHERE a.document_id = :documentId AND a.status <> 'REJECTED')",
            nativeQuery = true)
    long countDocumentInUse(@Param("documentId") String documentId);

    @Query("select r from OrganizationReviewJpaEntity r where (:kind is null or r.kind = :kind)"
            + " and (:stage is null or r.stage = :stage) order by r.createdAt asc, r.reviewId asc")
    Page<OrganizationReviewJpaEntity> queue(@Param("kind") OrganizationReviewKind kind,
                                            @Param("stage") OrganizationReviewStage stage, Pageable pageable);
}
