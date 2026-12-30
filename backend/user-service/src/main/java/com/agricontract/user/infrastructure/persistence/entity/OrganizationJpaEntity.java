package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.OrganizationStatus;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;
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
@Table(name = "organization")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationJpaEntity {

    @Id
    @Column(name = "organization_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String organizationId;

    @Column(name = "tax_code", nullable = false, length = 14)
    private String taxCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrganizationType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "trading_role", nullable = false, length = 10)
    private TradingRole tradingRole;

    @Column(name = "legal_name", nullable = false)
    private String legalName;

    @Column(length = 500)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrganizationStatus status;

    @Column(name = "legal_representative_name", length = 200)
    private String legalRepresentativeName;

    @Column(name = "legal_representative_contact", length = 200)
    private String legalRepresentativeContact;

    @Column(name = "legal_representative_user_id")
    private String legalRepresentativeUserId;

    @Column(name = "bank_code", length = 20)
    private String bankCode;

    @Column(name = "bank_account_number", length = 19)
    private String bankAccountNumber;

    @Column(name = "bank_account_holder_name", length = 200)
    private String bankAccountHolderName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    // Written only by OrganizationJpaRepository.applyLockChange, so a save cannot undo a newer lock.
    @Column(name = "locked_until", insertable = false, updatable = false)
    private Instant lockedUntil;
}
