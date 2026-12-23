package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationReviewJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationReviewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationReviewRepositoryImpl implements OrganizationReviewRepository {

    private final OrganizationReviewJpaRepository jpaRepository;
    private final OrganizationReviewMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(OrganizationReview review) {
        jpaRepository.saveAndFlush(mapper.toJpaEntity(review));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(OrganizationReview review) {
        OrganizationReviewJpaEntity entity = jpaRepository.findById(review.getReviewId()).orElseThrow();
        mapper.copyState(review, entity);
        jpaRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<OrganizationReview> findById(String reviewId) {
        return jpaRepository.findById(reviewId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<OrganizationReview> lockById(String reviewId) {
        return jpaRepository.findByIdForUpdate(reviewId).map(mapper::toDomain);
    }

    @Override
    public boolean documentInUse(String documentId) {
        return jpaRepository.countDocumentInUse(documentId) > 0;
    }

    @Override
    public Optional<OrganizationReview> findByApplication(String applicationId) {
        return jpaRepository.findByApplicationId(applicationId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<OrganizationReview> lockWaitingCheckerByMaker(String makerOperatorId) {
        return jpaRepository.findByMakerAndStageForUpdate(makerOperatorId, OrganizationReviewStage.WAITING_CHECKER)
                .stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean existsOpen(OrganizationReviewKind kind, String organizationId) {
        return jpaRepository.existsByKindAndExistingOrganizationIdAndStageNotIn(kind, organizationId,
                java.util.EnumSet.of(OrganizationReviewStage.APPROVED, OrganizationReviewStage.REJECTED));
    }

    @Override
    public UserProfileRepository.PageSlice<OrganizationReview> page(OrganizationReviewKind kind,
                                                                    OrganizationReviewStage stage, int page,
                                                                    int size) {
        Page<OrganizationReviewJpaEntity> result = jpaRepository.queue(kind, stage, PageRequest.of(page, size));
        return new UserProfileRepository.PageSlice<>(result.getContent().stream().map(mapper::toDomain).toList(),
                result.getTotalElements());
    }
}
