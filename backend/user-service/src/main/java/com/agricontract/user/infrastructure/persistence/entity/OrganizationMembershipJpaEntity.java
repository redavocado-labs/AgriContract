package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.MembershipStatus;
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
@Table(name = "organization_membership")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationMembershipJpaEntity {

    @Id
    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "organization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "legal_representative", nullable = false)
    private boolean legalRepresentative;

    @Column(name = "can_trade", nullable = false)
    private boolean canTrade;

    @Column(name = "can_sign", nullable = false)
    private boolean canSign;

    @Column(name = "can_administer", nullable = false)
    private boolean canAdminister;

    @Column(name = "authorization_expires_at")
    private Instant authorizationExpiresAt;

    @Column(name = "administer_expires_at")
    private Instant administerExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MembershipStatus status;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "suspension_reason", length = 1000)
    private String suspensionReason;

    @Column(name = "suspension_review_id", length = 36, columnDefinition = "CHAR(36)")
    private String suspensionReviewId;

    @Enumerated(EnumType.STRING)
    @Column(name = "suspension_review_kind", length = 30)
    private OrganizationReviewKind suspensionReviewKind;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;
}
