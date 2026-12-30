package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.exception.DuplicateOrganizationException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationRepositoryImpl implements OrganizationRepository {

    private final OrganizationJpaRepository jpaRepository;
    private final OrganizationMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(Organization organization) {
        if (jpaRepository.existsById(organization.getOrganizationId())) {
            throw new DuplicateOrganizationException(organization.getTaxCode());
        }
        try {
            jpaRepository.saveAndFlush(mapper.toJpaEntity(organization));
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException e) {
            // Two first approvals of one tax code: the UNIQUE key, or InnoDB's deadlock on the gap both locked.
            throw new DuplicateOrganizationException(organization.getTaxCode());
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(Organization organization) {
        OrganizationJpaEntity entity = jpaRepository.findById(organization.getOrganizationId()).orElseThrow();
        entity.setStatus(organization.getStatus());
        entity.setLegalRepresentativeUserId(organization.getLegalRepresentativeUserId());
        entity.setLegalRepresentativeName(organization.getLegalRepresentativeName());
        entity.setLegalRepresentativeContact(organization.getLegalRepresentativeContact());
        entity.setBankCode(organization.getBankCode());
        entity.setBankAccountNumber(organization.getBankAccountNumber());
        entity.setBankAccountHolderName(organization.getBankAccountHolderName());
        jpaRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<Organization> findById(String organizationId) {
        return jpaRepository.findById(organizationId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Organization> lockById(String organizationId) {
        return jpaRepository.findByIdForUpdate(organizationId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Organization> lockByTaxCode(String taxCode) {
        return jpaRepository.findByTaxCodeForUpdate(taxCode).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean applyLockChange(String organizationId, java.time.Instant until, long lockRevision) {
        return jpaRepository.applyLockChange(organizationId, until, lockRevision) > 0;
    }

    @Override
    public Optional<Organization> findByTaxCode(String taxCode) {
        return jpaRepository.findByTaxCode(taxCode).map(mapper::toDomain);
    }
}
