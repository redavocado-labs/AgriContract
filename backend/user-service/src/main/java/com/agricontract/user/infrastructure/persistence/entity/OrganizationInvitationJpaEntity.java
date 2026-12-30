package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.InvitationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "organization_invitation")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationInvitationJpaEntity {

    @Id
    @Column(name = "invitation_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String invitationId;

    @Column(name = "organization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(nullable = false)
    private String email;

    @Column(name = "can_trade", nullable = false)
    private boolean canTrade;

    @Column(name = "can_administer", nullable = false)
    private boolean canAdminister;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvitationStatus status;

    @Column(name = "invited_by_user_id", nullable = false)
    private String invitedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "decided_at")
    private Instant decidedAt;
}
