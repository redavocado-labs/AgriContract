package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.vo.OrganizationApplicationStatus;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationApplicationJpaEntity;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationApplicationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class OrganizationApplicationRepositoryImpl implements OrganizationApplicationRepository {

    private final OrganizationApplicationJpaRepository jpaRepository;
    private final OrganizationApplicationMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(OrganizationApplication application) {
        jpaRepository.saveAndFlush(mapper.toJpaEntity(application));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(OrganizationApplication application) {
        OrganizationApplicationJpaEntity entity = jpaRepository.findById(application.getApplicationId())
                .orElseThrow();
        mapper.copyState(application, entity);
        jpaRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<OrganizationApplication> findById(String applicationId) {
        return jpaRepository.findById(applicationId).map(mapper::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<OrganizationApplication> lockById(String applicationId) {
        return jpaRepository.findByIdForUpdate(applicationId).map(mapper::toDomain);
    }

    @Override
    public List<OrganizationApplication> findByApplicant(String applicantUserId) {
        return jpaRepository.findByApplicantUserIdOrderBySubmittedAtDescApplicationIdDesc(applicantUserId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<OrganizationApplication> findOpening(String organizationId) {
        return jpaRepository.findApprovedByOrganization(organizationId, Limit.of(1)).stream().findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public boolean existsOpenByApplicant(String applicantUserId) {
        return jpaRepository.existsByApplicantUserIdAndStatusIn(applicantUserId,
                EnumSet.of(OrganizationApplicationStatus.SUBMITTED,
                        OrganizationApplicationStatus.NEEDS_MORE_DOCUMENTS));
    }

    @Override
    public boolean existsByTaxCodeFromAnotherApplicant(String taxCode, String applicantUserId) {
        return jpaRepository.existsByTaxCodeAndApplicantUserIdNot(taxCode, applicantUserId);
    }

    @Override
    public boolean existsByContactUnderAnotherTaxCode(String contact, String taxCode) {
        return jpaRepository.existsByLegalRepresentativeContactAndTaxCodeNot(contact.trim(), taxCode);
    }
}
