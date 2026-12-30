package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.AuthorizationRevoker;
import com.agricontract.user.domain.model.vo.AuthorizationStatus;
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
@Table(name = "organization_authorization")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationAuthorizationJpaEntity {

    @Id
    @Column(name = "authorization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String authorizationId;

    @Column(name = "organization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "member_user_id", nullable = false)
    private String memberUserId;

    @Column(name = "review_id", length = 36, columnDefinition = "CHAR(36)")
    private String reviewId;

    @Column(name = "document_id", length = 36, columnDefinition = "CHAR(36)")
    private String documentId;

    @Column(name = "letter_number", length = 100)
    private String letterNumber;

    @Column(name = "can_sign", nullable = false)
    private boolean canSign;

    @Column(name = "can_administer", nullable = false)
    private boolean canAdminister;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AuthorizationStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "submitted_by_user_id", nullable = false)
    private String submittedByUserId;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoked_by", length = 40)
    private AuthorizationRevoker revokedBy;
}
