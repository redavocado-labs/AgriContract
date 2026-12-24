package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "organization_review")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationReviewJpaEntity {

    @Id
    @Column(name = "review_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String reviewId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrganizationReviewKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrganizationReviewStage stage;

    @Column(name = "tax_code", nullable = false, length = 14)
    private String taxCode;

    @Column(name = "application_id", length = 36, columnDefinition = "CHAR(36)")
    private String applicationId;

    @Column(name = "applicant_user_id")
    private String applicantUserId;

    @Column(name = "existing_organization_id", length = 36, columnDefinition = "CHAR(36)")
    private String existingOrganizationId;

    @Column(name = "maker_operator_id")
    private String makerOperatorId;

    @Column(columnDefinition = "JSON")
    private String proposal;

    @Column(name = "proposed_at")
    private Instant proposedAt;

    @Column(name = "checker_operator_id")
    private String checkerOperatorId;

    @Column(name = "checker_note", length = 1000)
    private String checkerNote;

    @Column(name = "override_reason", length = 1000)
    private String overrideReason;

    @Column(name = "cancellation_reason", length = 30)
    private String cancellationReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Version
    @Column(nullable = false)
    private long version;
}
