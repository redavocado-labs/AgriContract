package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.infrastructure.persistence.mapper.OrganizationAuditEventMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class OrganizationAuditRepositoryImpl implements OrganizationAuditRepository {

    private final OrganizationAuditEventJpaRepository jpaRepository;
    private final OrganizationAuditEventMapper mapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(OrganizationAuditEvent event) {
        jpaRepository.save(mapper.toJpaEntity(event));
    }
}
