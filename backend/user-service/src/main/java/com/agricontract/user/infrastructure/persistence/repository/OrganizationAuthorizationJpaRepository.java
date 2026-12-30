package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.AuthorizationStatus;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationAuthorizationJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrganizationAuthorizationJpaRepository
        extends JpaRepository<OrganizationAuthorizationJpaEntity, String> {

    Optional<OrganizationAuthorizationJpaEntity> findByReviewId(String reviewId);

    List<OrganizationAuthorizationJpaEntity> findByOrganizationIdOrderBySubmittedAtDescAuthorizationIdAsc(String id);

    List<OrganizationAuthorizationJpaEntity> findByOrganizationIdAndMemberUserIdAndStatusOrderByExpiresAtDesc(
            String organizationId, String memberUserId, AuthorizationStatus status);

    boolean existsByOrganizationIdAndMemberUserIdAndStatus(String organizationId, String memberUserId,
                                                           AuthorizationStatus status);

    @Query("select new com.agricontract.user.domain.repository.OrganizationAuthorizationRepository$Ending("
            + "a.authorizationId, a.organizationId) from OrganizationAuthorizationJpaEntity a"
            + " where a.status = :active and a.expiresAt <= :until order by a.expiresAt, a.authorizationId")
    List<OrganizationAuthorizationRepository.Ending> findEndingBy(@Param("active") AuthorizationStatus active,
                                                                  @Param("until") Instant until);
}
