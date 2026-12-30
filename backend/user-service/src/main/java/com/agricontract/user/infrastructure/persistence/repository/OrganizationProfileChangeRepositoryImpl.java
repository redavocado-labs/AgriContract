package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.repository.OrganizationProfileChangeRepository;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationProfileChangeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationProfileChangeRepositoryImpl implements OrganizationProfileChangeRepository {

    private final OrganizationProfileChangeJpaRepository jpaRepository;
    private final OrganizationProfileChangeMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(OrganizationProfileChange change) {
        jpaRepository.saveAndFlush(mapper.toJpaEntity(change));
    }

    @Override
    public Optional<OrganizationProfileChange> findProfileChange(String changeId) {
        return jpaRepository.findById(changeId).map(mapper::toDomain);
    }

    @Override
    public Optional<OrganizationProfileChange> findProfileChangeByReview(String reviewId) {
        return jpaRepository.findByReviewId(reviewId).map(mapper::toDomain);
    }
}
