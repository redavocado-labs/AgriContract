package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationApplicationStatus;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "organization_application")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationApplicationJpaEntity {

    @Id
    @Column(name = "application_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String applicationId;

    @Column(name = "applicant_user_id", nullable = false)
    private String applicantUserId;

    @Column(name = "tax_code", nullable = false, length = 14)
    private String taxCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "organization_type", nullable = false, length = 20)
    private OrganizationType organizationType;

    @Enumerated(EnumType.STRING)
    @Column(name = "trading_role", nullable = false, length = 10)
    private TradingRole tradingRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "applicant_capacity", nullable = false, length = 30)
    private ApplicantCapacity applicantCapacity;

    @Column(name = "legal_representative_name", length = 200)
    private String legalRepresentativeName;

    @Column(name = "legal_representative_contact", length = 200)
    private String legalRepresentativeContact;

    // comma list of OrganizationPermission
    @Column(name = "requested_permissions", nullable = false, length = 40)
    private String requestedPermissions;

    @Column(name = "authorization_expires_on")
    private LocalDate authorizationExpiresOn;

    @Column(name = "bank_code", nullable = false, length = 20)
    private String bankCode;

    @Column(name = "bank_account_number", nullable = false, length = 19)
    private String bankAccountNumber;

    @Column(name = "bank_account_holder_name", length = 200)
    private String bankAccountHolderName;

    @Column(name = "confirmed_tax_lookup", nullable = false)
    private boolean confirmedTaxLookup;

    @Column(name = "confirmed_bank_account", nullable = false)
    private boolean confirmedBankAccount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrganizationApplicationStatus status;

    @Column(name = "requested_documents", nullable = false, columnDefinition = "JSON")
    private String requestedDocuments;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "organization_application_document",
            joinColumns = @JoinColumn(name = "application_id"))
    @OrderColumn(name = "position")
    @Column(name = "document_id", length = 36, columnDefinition = "CHAR(36)")
    private List<String> documentIds = new ArrayList<>();
}
