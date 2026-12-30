package com.agricontract.user.infrastructure.persistence.repository;

import java.time.Instant;
import org.springframework.data.jpa.repository.Modifying;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrganizationJpaRepository extends JpaRepository<OrganizationJpaEntity, String> {
    Optional<OrganizationJpaEntity> findByTaxCode(String taxCode);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE organization SET locked_until = :until, last_lock_revision = :revision"
            + " WHERE organization_id = :id AND last_lock_revision < :revision", nativeQuery = true)
    int applyLockChange(@Param("id") String organizationId, @Param("until") Instant until,
                        @Param("revision") long lockRevision);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrganizationJpaEntity o where o.organizationId = :id")
    Optional<OrganizationJpaEntity> findByIdForUpdate(@Param("id") String organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrganizationJpaEntity o where o.taxCode = :taxCode")
    Optional<OrganizationJpaEntity> findByTaxCodeForUpdate(@Param("taxCode") String taxCode);
}
