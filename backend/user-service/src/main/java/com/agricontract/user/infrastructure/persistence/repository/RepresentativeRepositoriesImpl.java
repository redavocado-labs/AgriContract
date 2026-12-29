package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.RepresentativeChange;
import com.agricontract.user.domain.model.RepresentativeRequest;
import com.agricontract.user.domain.repository.OrganizationNoticeTokenRepository;
import com.agricontract.user.domain.repository.RepresentativeChangeRepository;
import com.agricontract.user.domain.repository.RepresentativeRequestRepository;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationNoticeTokenJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.RepresentativeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

// Representative requests, changes and notice tokens (#836): small append-mostly tables, one adapter.
@Repository
@RequiredArgsConstructor
public class RepresentativeRepositoriesImpl implements RepresentativeRequestRepository, RepresentativeChangeRepository,
        OrganizationNoticeTokenRepository {

    private final RepresentativeRequestJpaRepository requests;
    private final RepresentativeChangeJpaRepository changes;
    private final OrganizationNoticeTokenJpaRepository tokens;
    private final RepresentativeMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(RepresentativeRequest request) {
        requests.saveAndFlush(mapper.toJpaEntity(request));
    }

    @Override
    public Optional<RepresentativeRequest> findByReview(String reviewId) {
        return requests.findByReviewId(reviewId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(RepresentativeChange change) {
        changes.saveAndFlush(mapper.toJpaEntity(change));
    }

    @Override
    public Optional<RepresentativeChange> findChangeByReview(String reviewId) {
        return changes.findByReviewId(reviewId).map(mapper::toDomain);
    }

    @Override
    public Optional<RepresentativeChange> findById(String changeId) {
        return changes.findById(changeId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(String tokenHash, String organizationId, String memberUserId, Instant createdAt) {
        OrganizationNoticeTokenJpaEntity e = new OrganizationNoticeTokenJpaEntity();
        e.setTokenHash(tokenHash);
        e.setOrganizationId(organizationId);
        e.setMemberUserId(memberUserId);
        e.setCreatedAt(createdAt);
        tokens.saveAndFlush(e);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<NoticeTarget> use(String tokenHash, String organizationId, Instant at) {
        return tokens.findByIdForUpdate(tokenHash).filter(t -> t.getUsedAt() == null)
                .filter(t -> t.getOrganizationId().equals(organizationId)).map(t -> {
            t.setUsedAt(at);
            tokens.saveAndFlush(t);
            return new NoticeTarget(t.getOrganizationId(), t.getMemberUserId());
        });
    }
}
