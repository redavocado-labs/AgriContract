package com.agricontract.user.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "organization_profile_change")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationProfileChangeJpaEntity {

    @Id
    @Column(name = "change_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String changeId;

    @Column(name = "review_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String reviewId;

    @Column(name = "organization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "requested_by_user_id", nullable = false)
    private String requestedByUserId;

    @Column(name = "bank_code", nullable = false, length = 20)
    private String bankCode;

    @Column(name = "bank_account_number", nullable = false, length = 19)
    private String bankAccountNumber;

    @Column(name = "bank_account_holder_name", nullable = false, length = 200)
    private String bankAccountHolderName;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;
}
