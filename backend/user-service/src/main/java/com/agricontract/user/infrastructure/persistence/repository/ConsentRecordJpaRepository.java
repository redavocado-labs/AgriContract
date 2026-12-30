package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.infrastructure.persistence.entity.ConsentRecordJpaEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ConsentRecordJpaRepository extends JpaRepository<ConsentRecordJpaEntity, Long> {

    String VISIBLE = """
             (r.organizationId = :organizationId or (r.organizationId is null and r.actorUserId = :userId))
             and (:code is null or r.code = :code) and (:scopeId is null or r.scopeId = :scopeId)
            """;

    Optional<ConsentRecordJpaEntity> findByConsentRecordId(String consentRecordId);

    @Query("select c from ConsentRecordJpaEntity c where c.id in (select max(r.id) from ConsentRecordJpaEntity r where "
            + VISIBLE + " group by r.code, r.scopeType, r.scopeId) order by c.id desc")
    List<ConsentRecordJpaEntity> findCurrent(@Param("userId") String userId,
                                             @Param("organizationId") String organizationId,
                                             @Param("code") String code, @Param("scopeId") String scopeId);

    @Query("select r from ConsentRecordJpaEntity r where " + VISIBLE + " order by r.id desc")
    List<ConsentRecordJpaEntity> findHistory(@Param("userId") String userId,
                                             @Param("organizationId") String organizationId,
                                             @Param("code") String code, @Param("scopeId") String scopeId,
                                             Pageable page);

    @Query("select count(r) from ConsentRecordJpaEntity r where " + VISIBLE)
    long countHistory(@Param("userId") String userId, @Param("organizationId") String organizationId,
                      @Param("code") String code, @Param("scopeId") String scopeId);

    @Query("select c from ConsentRecordJpaEntity c where c.id in (select max(r.id) from ConsentRecordJpaEntity r "
            + "where r.scopeId in :scopeIds group by r.code, r.scopeType, r.scopeId)")
    List<ConsentRecordJpaEntity> findCurrentByScopeIds(@Param("scopeIds") Collection<String> scopeIds);
}
