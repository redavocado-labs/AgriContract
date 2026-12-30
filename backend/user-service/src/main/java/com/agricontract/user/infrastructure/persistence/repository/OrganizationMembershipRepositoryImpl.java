package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.exception.DuplicateMembershipException;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationMembershipJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationMembershipMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationMembershipRepositoryImpl implements OrganizationMembershipRepository {

    private final OrganizationMembershipJpaRepository jpaRepository;
    private final OrganizationMembershipMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(OrganizationMembership membership) {
        if (jpaRepository.existsById(membership.getUserId())) {
            throw new DuplicateMembershipException(membership.getUserId());
        }
        try {
            jpaRepository.saveAndFlush(mapper.toJpaEntity(membership));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateMembershipException(membership.getUserId());
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(OrganizationMembership membership) {
        OrganizationMembershipJpaEntity entity = jpaRepository.findById(membership.getUserId()).orElseThrow();
        mapper.copyState(membership, entity);
        jpaRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<OrganizationMembership> findByUser(String userId) {
        return jpaRepository.findById(userId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<OrganizationMembership> lockByUser(String userId) {
        return jpaRepository.findByIdForUpdate(userId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<OrganizationMembership> lockSuspendedByReview(String reviewId) {
        return jpaRepository.findSuspendedByReviewForUpdate(reviewId, MembershipStatus.SUSPENDED).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public Optional<String> organizationIdOf(String userId) {
        return jpaRepository.findOrganizationId(userId);
    }

    @Override
    public List<OrganizationMembership> findByOrganization(String organizationId) {
        return jpaRepository.findByOrganizationIdOrderByJoinedAtAscUserIdAsc(organizationId).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(String userId) {
        jpaRepository.deleteById(userId);
        jpaRepository.flush();
    }

    @Override
    public long countSigners(String organizationId, Instant now) {
        return jpaRepository.countSigners(organizationId, MembershipStatus.ACTIVE, now);
    }
}
