package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.OrganizationAuditEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationAuditEventJpaRepository extends JpaRepository<OrganizationAuditEventJpaEntity, Long> {
}
