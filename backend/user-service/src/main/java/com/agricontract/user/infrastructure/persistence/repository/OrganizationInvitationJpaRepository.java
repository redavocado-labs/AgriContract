package com.agricontract.user.infrastructure.persistence.repository;

import com.agricontract.user.domain.model.vo.InvitationStatus;
import com.agricontract.user.infrastructure.persistence.entity.OrganizationInvitationJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrganizationInvitationJpaRepository extends JpaRepository<OrganizationInvitationJpaEntity, String> {

    @Query("select i.organizationId from OrganizationInvitationJpaEntity i where i.invitationId = :id")
    Optional<String> findOrganizationId(@Param("id") String invitationId);

    List<OrganizationInvitationJpaEntity> findByOrganizationIdOrderByCreatedAtDescInvitationIdAsc(String id);

    List<OrganizationInvitationJpaEntity> findByEmailOrderByCreatedAtDescInvitationIdAsc(String email);

    boolean existsByOrganizationIdAndEmailAndStatusAndExpiresAtAfter(String organizationId, String email,
                                                                     InvitationStatus status, Instant now);
}
