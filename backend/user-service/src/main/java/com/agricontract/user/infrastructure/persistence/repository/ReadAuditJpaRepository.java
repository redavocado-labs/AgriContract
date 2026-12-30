package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.ReadAuditJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface ReadAuditJpaRepository extends JpaRepository<ReadAuditJpaEntity, Long> {

    @Query("""
            select r from ReadAuditJpaEntity r
            where (:actorId is null or r.actorId = :actorId)
              and (:from is null or r.accessedAt >= :from)
              and (:to is null or r.accessedAt < :to)
            """)
    Page<ReadAuditJpaEntity> search(@Param("actorId") String actorId, @Param("from") Instant from,
                                    @Param("to") Instant to, Pageable pageable);
}
