package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.RoleChangeJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoleChangeJpaRepository extends JpaRepository<RoleChangeJpaEntity, Long> {

    @Query("select r from RoleChangeJpaEntity r where :targetUserId is null or r.targetUserId = :targetUserId")
    Page<RoleChangeJpaEntity> search(@Param("targetUserId") String targetUserId, Pageable pageable);
}
