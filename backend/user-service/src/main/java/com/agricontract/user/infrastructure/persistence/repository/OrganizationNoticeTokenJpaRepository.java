package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.OrganizationNoticeTokenJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrganizationNoticeTokenJpaRepository extends JpaRepository<OrganizationNoticeTokenJpaEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from OrganizationNoticeTokenJpaEntity t where t.tokenHash = :hash")
    Optional<OrganizationNoticeTokenJpaEntity> findByIdForUpdate(@Param("hash") String tokenHash);
}
