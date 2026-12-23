package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.OrganizationJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrganizationJpaRepository extends JpaRepository<OrganizationJpaEntity, String> {
    Optional<OrganizationJpaEntity> findByTaxCode(String taxCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrganizationJpaEntity o where o.organizationId = :id")
    Optional<OrganizationJpaEntity> findByIdForUpdate(@Param("id") String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrganizationJpaEntity o where o.taxCode = :taxCode")
    Optional<OrganizationJpaEntity> findByTaxCodeForUpdate(@Param("taxCode") String taxCode);
}
