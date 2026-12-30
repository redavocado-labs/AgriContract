package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationApplicationStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;
import lombok.Getter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A request to open or join an organization by tax code (design §10.6, submitOrganizationApplication). The applicant
 * only ever sees this row's progress; whether the tax code already has an organization is the OPERATOR's to know.
 */
@Getter
public class OrganizationApplication {

    public static final Pattern TAX_CODE = Pattern.compile("^[0-9]{10}(-[0-9]{3})?$");
    public static final int MAX_DOCUMENTS = 10;
    /** A letter is valid for at most 12 months (design §10.4). */
    public static final int MAX_AUTHORIZATION_MONTHS = 12;

    private final String applicationId;
    private final String applicantUserId;
    private final String taxCode;
    private final OrganizationType organizationType;
    private final TradingRole tradingRole;
    private final ApplicantCapacity applicantCapacity;
    private final String legalRepresentativeName;
    private final String legalRepresentativeContact;
    private final Set<OrganizationPermission> requestedPermissions;
    private final LocalDate authorizationExpiresOn;
    private final String bankCode;
    private final String bankAccountNumber;
    // As the bank returned it at the submission (D142); null for an application submitted before #884.
    private final String bankAccountHolderName;
    private final boolean confirmedTaxLookup;
    private final boolean confirmedBankAccount;
    private final Instant submittedAt;
    private final List<String> documentIds;
    private OrganizationApplicationStatus status;
    private List<String> requestedDocuments;
    private String rejectionReason;
    private Instant decidedAt;

    private OrganizationApplication(String applicationId, String applicantUserId, String taxCode,
                                    OrganizationType organizationType, TradingRole tradingRole,
                                    ApplicantCapacity applicantCapacity, String legalRepresentativeName,
                                    String legalRepresentativeContact,
                                    Set<OrganizationPermission> requestedPermissions,
                                    LocalDate authorizationExpiresOn, String bankCode, String bankAccountNumber,
                                    String bankAccountHolderName, boolean confirmedTaxLookup,
                                    boolean confirmedBankAccount, Instant submittedAt,
                                    List<String> documentIds, OrganizationApplicationStatus status,
                                    List<String> requestedDocuments, String rejectionReason, Instant decidedAt) {
        this.applicationId = Objects.requireNonNull(applicationId, "applicationId");
        this.applicantUserId = Objects.requireNonNull(applicantUserId, "applicantUserId");
        this.taxCode = Objects.requireNonNull(taxCode, "taxCode");
        this.organizationType = Objects.requireNonNull(organizationType, "organizationType");
        this.tradingRole = Objects.requireNonNull(tradingRole, "tradingRole");
        this.applicantCapacity = Objects.requireNonNull(applicantCapacity, "applicantCapacity");
        this.legalRepresentativeName = legalRepresentativeName;
        this.legalRepresentativeContact = legalRepresentativeContact;
        this.requestedPermissions = requestedPermissions.isEmpty()
                ? EnumSet.noneOf(OrganizationPermission.class) : EnumSet.copyOf(requestedPermissions);
        this.authorizationExpiresOn = authorizationExpiresOn;
        this.bankCode = bankCode;
        this.bankAccountNumber = bankAccountNumber;
        this.bankAccountHolderName = bankAccountHolderName;
        this.confirmedTaxLookup = confirmedTaxLookup;
        this.confirmedBankAccount = confirmedBankAccount;
        this.submittedAt = Objects.requireNonNull(submittedAt, "submittedAt");
        this.documentIds = new ArrayList<>(documentIds);
        this.status = Objects.requireNonNull(status, "status");
        this.requestedDocuments = requestedDocuments == null ? List.of() : List.copyOf(requestedDocuments);
        this.rejectionReason = rejectionReason;
        this.decidedAt = decidedAt;
    }

    /**
     * A new application. The rules of OrganizationApplicationRequest that need no other data are checked here
     * (400): an AUTHORIZED_PERSON names the legal representative and the letter's permissions and end date, at
     * most 12 months after {@code today}; a LEGAL_REPRESENTATIVE is the representative and holds every permission.
     */
    public static OrganizationApplication submit(String applicationId, String applicantUserId, String taxCode,
                                                 OrganizationType type, TradingRole tradingRole,
                                                 ApplicantCapacity capacity, String legalRepresentativeName,
                                                 String legalRepresentativeContact,
                                                 Set<OrganizationPermission> requestedPermissions,
                                                 LocalDate authorizationExpiresOn, String bankCode,
                                                 String bankAccountNumber, String bankAccountHolderName,
                                                 boolean confirmedTaxLookup,
                                                 boolean confirmedBankAccount, List<String> documentIds,
                                                 Instant now, LocalDate today) {
        if (taxCode == null || !TAX_CODE.matcher(taxCode).matches()) {
            throw new IllegalArgumentException("taxCode must be 10 digits, optionally followed by -NNN");
        }
        if (documentIds == null || documentIds.isEmpty() || documentIds.size() > MAX_DOCUMENTS
                || Set.copyOf(documentIds).size() != documentIds.size()) {
            throw new IllegalArgumentException("documentIds must list 1 to " + MAX_DOCUMENTS + " distinct documents");
        }
        if (!confirmedTaxLookup) {
            throw new IllegalArgumentException("confirmedTaxLookup must be true: confirm the tax registry name first");
        }
        if (!confirmedBankAccount) {
            throw new IllegalArgumentException("confirmedBankAccount must be true: confirm the account holder first");
        }
        Set<OrganizationPermission> permissions = requestedPermissions == null ? Set.of() : requestedPermissions;
        if (capacity == ApplicantCapacity.AUTHORIZED_PERSON) {
            if (legalRepresentativeName == null || legalRepresentativeName.isBlank()
                    || legalRepresentativeContact == null || legalRepresentativeContact.isBlank()) {
                throw new IllegalArgumentException("legalRepresentative (fullName, email) is required for "
                        + "AUTHORIZED_PERSON");
            }
            if (permissions.isEmpty()) {
                throw new IllegalArgumentException("requestedPermissions must say what the letter grants");
            }
            if (authorizationExpiresOn == null) {
                throw new IllegalArgumentException("authorizationExpiresOn is required for AUTHORIZED_PERSON");
            }
            if (!authorizationExpiresOn.isAfter(today)
                    || authorizationExpiresOn.isAfter(today.plusMonths(MAX_AUTHORIZATION_MONTHS))) {
                throw new IllegalArgumentException("authorizationExpiresOn must be after today and at most "
                        + MAX_AUTHORIZATION_MONTHS + " months ahead");
            }
        } else {
            // The representative applies for themself: no letter, and the representative holds every permission.
            // Their declared full name is kept (OPERATORs compare it with representative requests, §10.5).
            legalRepresentativeName = legalRepresentativeName == null || legalRepresentativeName.isBlank()
                    ? null : legalRepresentativeName;
            legalRepresentativeContact = null;
            permissions = EnumSet.allOf(OrganizationPermission.class);
            authorizationExpiresOn = null;
        }
        return new OrganizationApplication(applicationId, applicantUserId, taxCode, type, tradingRole, capacity,
                legalRepresentativeName == null ? null : legalRepresentativeName.trim(),
                legalRepresentativeContact == null ? null : legalRepresentativeContact.trim(), permissions,
                authorizationExpiresOn, bankCode, bankAccountNumber,
                Objects.requireNonNull(bankAccountHolderName, "bankAccountHolderName"), true, true, now, documentIds,
                OrganizationApplicationStatus.SUBMITTED, List.of(), null, null);
    }

    public static OrganizationApplication reconstitute(String applicationId, String applicantUserId, String taxCode,
                                                       OrganizationType type, TradingRole tradingRole,
                                                       ApplicantCapacity capacity, String legalRepresentativeName,
                                                       String legalRepresentativeContact,
                                                       Set<OrganizationPermission> requestedPermissions,
                                                       LocalDate authorizationExpiresOn, String bankCode,
                                                       String bankAccountNumber, String bankAccountHolderName,
                                                       boolean confirmedTaxLookup,
                                                       boolean confirmedBankAccount, Instant submittedAt,
                                                       List<String> documentIds,
                                                       OrganizationApplicationStatus status,
                                                       List<String> requestedDocuments, String rejectionReason,
                                                       Instant decidedAt) {
        return new OrganizationApplication(applicationId, applicantUserId, taxCode, type, tradingRole, capacity,
                legalRepresentativeName, legalRepresentativeContact, requestedPermissions, authorizationExpiresOn,
                bankCode, bankAccountNumber, bankAccountHolderName, confirmedTaxLookup, confirmedBankAccount,
                submittedAt, documentIds,
                status, requestedDocuments, rejectionReason, decidedAt);
    }

    public void documentsRequested(List<String> what) {
        status = OrganizationApplicationStatus.NEEDS_MORE_DOCUMENTS;
        requestedDocuments = List.copyOf(what);
    }

    /**
     * The applicant answered NEEDS_MORE_DOCUMENTS; the documents not already attached are added. MAX_DOCUMENTS
     * limits each request, not the total, so an application can always answer a request for more.
     */
    public List<String> addDocuments(List<String> more) {
        if (more.size() > MAX_DOCUMENTS) {
            throw new IllegalArgumentException("A request adds at most " + MAX_DOCUMENTS + " documents");
        }
        List<String> added = more.stream().distinct().filter(id -> !documentIds.contains(id)).toList();
        documentIds.addAll(added);
        status = OrganizationApplicationStatus.SUBMITTED;
        requestedDocuments = List.of();
        return added;
    }

    public void approved(Instant at) {
        status = OrganizationApplicationStatus.APPROVED;
        decidedAt = at;
    }

    public void rejected(String reason, Instant at) {
        status = OrganizationApplicationStatus.REJECTED;
        rejectionReason = reason;
        decidedAt = at;
    }

    public List<String> getDocumentIds() {
        return List.copyOf(documentIds);
    }

    public Set<OrganizationPermission> getRequestedPermissions() {
        return requestedPermissions.isEmpty()
                ? EnumSet.noneOf(OrganizationPermission.class) : EnumSet.copyOf(requestedPermissions);
    }

    /** Last 4 digits only (D142). */
    public String maskedBankAccount() {
        return Organization.mask(bankAccountNumber);
    }
}
