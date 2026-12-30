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
@Table(name = "consent_record")
@Getter
@Setter
@NoArgsConstructor
public class ConsentRecordJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "consent_record_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String consentRecordId;

    @Column(nullable = false, length = 40)
    private String code;

    @Column(name = "scope_type", nullable = false, length = 30)
    private String scopeType;

    @Column(name = "scope_id", nullable = false, length = 64)
    private String scopeId;

    @Column(nullable = false, length = 10)
    private String action;

    @Column(name = "statement_version", nullable = false, length = 20)
    private String statementVersion;

    @Column(name = "statement_hash", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String statementHash;

    @Column(name = "actor_user_id", nullable = false)
    private String actorUserId;

    @Column(name = "organization_id", length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;
}
