package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationMembershipJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrganizationMembershipJpaRepository extends JpaRepository<OrganizationMembershipJpaEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from OrganizationMembershipJpaEntity m where m.userId = :userId")
    Optional<OrganizationMembershipJpaEntity> findByIdForUpdate(@Param("userId") String userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from OrganizationMembershipJpaEntity m where m.suspensionReviewId = :reviewId"
            + " and m.status = :suspended order by m.userId")
    List<OrganizationMembershipJpaEntity> findSuspendedByReviewForUpdate(@Param("reviewId") String reviewId,
                                                                         @Param("suspended") MembershipStatus s);

    @Query("select m.organizationId from OrganizationMembershipJpaEntity m where m.userId = :userId")
    Optional<String> findOrganizationId(@Param("userId") String userId);

    List<OrganizationMembershipJpaEntity> findByOrganizationIdOrderByJoinedAtAscUserIdAsc(String organizationId);

    // SIGN in effect at now: the legal representative, or a letter with SIGN that has not ended (it ends after
    // authorizationExpiresAt, 23:59:59.999 of its last day).
    @Query("select count(m) from OrganizationMembershipJpaEntity m where m.organizationId = :organizationId"
            + " and m.status = :active and (m.legalRepresentative = true"
            + " or (m.canSign = true and m.authorizationExpiresAt >= :now))")
    long countSigners(@Param("organizationId") String organizationId, @Param("active") MembershipStatus active,
                      @Param("now") Instant now);
}
