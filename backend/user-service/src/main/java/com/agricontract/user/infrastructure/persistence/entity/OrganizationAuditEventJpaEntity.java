package com.agricontract.user.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "organization_audit_event")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationAuditEventJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_id", nullable = false)
    private String actorId;

    @Column(name = "actor_role", nullable = false, length = 30)
    private String actorRole;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(name = "organization_id", length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "application_id", length = 36, columnDefinition = "CHAR(36)")
    private String applicationId;

    @Column(name = "review_id", length = 36, columnDefinition = "CHAR(36)")
    private String reviewId;

    @Column(length = 1000)
    private String reason;

    @Column(nullable = false, columnDefinition = "JSON")
    private String details;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
