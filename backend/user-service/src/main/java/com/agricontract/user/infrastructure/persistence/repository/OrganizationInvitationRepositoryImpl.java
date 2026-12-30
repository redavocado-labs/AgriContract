package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.OrganizationInvitation;
import com.agricontract.user.domain.model.vo.InvitationStatus;
import com.agricontract.user.domain.repository.OrganizationInvitationRepository;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationAccessMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationInvitationRepositoryImpl implements OrganizationInvitationRepository {

    private final OrganizationInvitationJpaRepository jpaRepository;
    private final OrganizationAccessMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(OrganizationInvitation invitation) {
        jpaRepository.saveAndFlush(mapper.toJpaEntity(invitation));
    }

    @Override
    public Optional<OrganizationInvitation> findById(String invitationId) {
        return jpaRepository.findById(invitationId).map(mapper::toDomain);
    }

    @Override
    public Optional<String> organizationIdOf(String invitationId) {
        return jpaRepository.findOrganizationId(invitationId);
    }

    @Override
    public List<OrganizationInvitation> findByOrganization(String organizationId) {
        return jpaRepository.findByOrganizationIdOrderByCreatedAtDescInvitationIdAsc(organizationId).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public List<OrganizationInvitation> findByEmail(String email) {
        return jpaRepository.findByEmailOrderByCreatedAtDescInvitationIdAsc(email).stream()
                .map(mapper::toDomain).toList();
    }

    @Override
    public boolean existsOpen(String organizationId, String email, Instant now) {
        return jpaRepository.existsByOrganizationIdAndEmailAndStatusAndExpiresAtAfter(organizationId, email,
                InvitationStatus.PENDING, now);
    }
}
