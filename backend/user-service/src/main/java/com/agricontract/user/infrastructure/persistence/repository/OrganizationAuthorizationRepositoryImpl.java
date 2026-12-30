package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.vo.AuthorizationStatus;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationAccessMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationAuthorizationRepositoryImpl implements OrganizationAuthorizationRepository {

    private final OrganizationAuthorizationJpaRepository jpaRepository;
    private final OrganizationAccessMapper mapper;
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(OrganizationAuthorization authorization) {
        jpaRepository.saveAndFlush(mapper.toJpaEntity(authorization));
    }

    @Override
    public Optional<OrganizationAuthorization> findById(String authorizationId) {
        return jpaRepository.findById(authorizationId).map(mapper::toDomain);
    }

    @Override
    public Optional<OrganizationAuthorization> findByReview(String reviewId) {
        return jpaRepository.findByReviewId(reviewId).map(mapper::toDomain);
    }

    @Override
    public List<OrganizationAuthorization> findByOrganization(String organizationId) {
        return jpaRepository.findByOrganizationIdOrderBySubmittedAtDescAuthorizationIdAsc(organizationId).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public List<OrganizationAuthorization> findActiveByMember(String organizationId, String memberUserId) {
        return jpaRepository.findByOrganizationIdAndMemberUserIdAndStatusOrderByExpiresAtDesc(organizationId,
                memberUserId, AuthorizationStatus.ACTIVE).stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean existsInReview(String organizationId, String memberUserId) {
        return jpaRepository.existsByOrganizationIdAndMemberUserIdAndStatus(organizationId, memberUserId,
                AuthorizationStatus.IN_REVIEW);
    }

    @Override
    public List<Ending> findActiveEndingBy(Instant until) {
        return jpaRepository.findEndingBy(AuthorizationStatus.ACTIVE, until);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean recordReminder(String authorizationId, LicenceReminderStage stage, Instant sentAt) {
        try {
            jdbc.update("INSERT INTO organization_authorization_reminder (authorization_id, stage, sent_at)"
                    + " VALUES (?, ?, ?)", authorizationId, stage.name(), Timestamp.from(sentAt));
            return true;
        } catch (DuplicateKeyException alreadySent) {
            return false;
        }
    }
}
