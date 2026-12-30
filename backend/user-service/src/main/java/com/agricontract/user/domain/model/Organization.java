package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationStatus;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

/**
 * The trading party (design §10.1, D132). Written when two OPERATORs approve the first application for its tax code;
 * taxCode is UNIQUE. legalRepresentativeUserId is null while the representative has no account (§10.5).
 */
@Getter
public class Organization {

    private final String organizationId;
    private final String taxCode;
    private final OrganizationType type;
    private final TradingRole tradingRole;
    private final String legalName;
    private final String address;
    private final Instant createdAt;
    private final Instant verifiedAt;
    private String bankCode;
    private String bankAccountNumber;
    // As the bank returned it (D142); null for an organization approved before the lookup existed (#884).
    private String bankAccountHolderName;
    private OrganizationStatus status;
    private String legalRepresentativeName;
    private String legalRepresentativeContact;
    private String legalRepresentativeUserId;
    // Projection of reputation-service's lock of the organization; only the lock event consumer changes it.
    private Instant lockedUntil;

    private Organization(String organizationId, String taxCode, OrganizationType type, TradingRole tradingRole,
                         String legalName, String address, OrganizationStatus status,
                         String legalRepresentativeName, String legalRepresentativeContact,
                         String legalRepresentativeUserId, String bankCode, String bankAccountNumber,
                         String bankAccountHolderName, Instant createdAt, Instant verifiedAt) {
        this.organizationId = Objects.requireNonNull(organizationId, "organizationId");
        this.taxCode = Objects.requireNonNull(taxCode, "taxCode");
        this.type = Objects.requireNonNull(type, "type");
        this.tradingRole = Objects.requireNonNull(tradingRole, "tradingRole");
        this.legalName = Objects.requireNonNull(legalName, "legalName");
        this.address = address;
        this.status = Objects.requireNonNull(status, "status");
        this.legalRepresentativeName = legalRepresentativeName;
        this.legalRepresentativeContact = legalRepresentativeContact;
        this.legalRepresentativeUserId = legalRepresentativeUserId;
        this.bankCode = bankCode;
        this.bankAccountNumber = bankAccountNumber;
        this.bankAccountHolderName = bankAccountHolderName;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.verifiedAt = verifiedAt;
    }

    /**
     * The organization of an approved first application. An applicant who is the legal representative becomes the
     * root member; an authorized applicant names a representative who may have no account. The representative's
     * name is the one the application declared, null when none was given (never the company's name).
     */
    public static Organization verified(String organizationId, OrganizationApplication application,
                                        String legalName, String address, Instant at) {
        boolean applicantIsRepresentative = application.getApplicantCapacity()
                == ApplicantCapacity.LEGAL_REPRESENTATIVE;
        return new Organization(organizationId, application.getTaxCode(), application.getOrganizationType(),
                application.getTradingRole(), legalName, address, OrganizationStatus.VERIFIED,
                application.getLegalRepresentativeName(),
                applicantIsRepresentative ? null : application.getLegalRepresentativeContact(),
                applicantIsRepresentative ? application.getApplicantUserId() : null,
                application.getBankCode(), application.getBankAccountNumber(),
                application.getBankAccountHolderName(), at, at);
    }

    public static Organization reconstitute(String organizationId, String taxCode, OrganizationType type,
                                            TradingRole tradingRole, String legalName, String address,
                                            OrganizationStatus status, String legalRepresentativeName,
                                            String legalRepresentativeContact, String legalRepresentativeUserId,
                                            String bankCode, String bankAccountNumber,
                                            String bankAccountHolderName, Instant createdAt,
                                            Instant verifiedAt, Instant lockedUntil) {
        Organization organization = new Organization(organizationId, taxCode, type, tradingRole, legalName, address, status,
                legalRepresentativeName, legalRepresentativeContact, legalRepresentativeUserId, bankCode,
                bankAccountNumber, bankAccountHolderName, createdAt, verifiedAt);
        organization.lockedUntil = lockedUntil;
        return organization;
    }

    /**
     * The representative of a verified organization joined with an account (design §10.5): the root member. The
     * name they declared replaces the stored one when given.
     */
    public void representativeJoined(String userId, String name) {
        this.legalRepresentativeUserId = Objects.requireNonNull(userId, "userId");
        if (name != null && !name.isBlank()) {
            this.legalRepresentativeName = name.trim();
            this.legalRepresentativeContact = null;
        }
    }

    /**
     * Two OPERATORs approved a change of representative (design §10.5): the new representative, with or without an
     * account, replaces the previous one.
     */
    public void representativeChanged(String name, String contact, String userId) {
        this.legalRepresentativeName = Objects.requireNonNull(name, "name");
        this.legalRepresentativeContact = contact;
        this.legalRepresentativeUserId = userId;
    }

    /** Two OPERATORs approved another bank account (design §10.6c); later transfers go to it. */
    public void bankAccountChanged(String bankCode, String accountNumber, String holderName) {
        this.bankCode = Objects.requireNonNull(bankCode, "bankCode");
        this.bankAccountNumber = Objects.requireNonNull(accountNumber, "accountNumber");
        this.bankAccountHolderName = Objects.requireNonNull(holderName, "holderName");
    }

    public boolean isVerified() {
        return status == OrganizationStatus.VERIFIED;
    }

    public boolean isLockedAt(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    public String maskedBankAccount() {
        return mask(bankAccountNumber);
    }

    /** "****1234": last 4 digits only (D142); null stays null. */
    public static String mask(String accountNumber) {
        if (accountNumber == null) {
            return null;
        }
        int keep = Math.min(4, accountNumber.length());
        return "*".repeat(accountNumber.length() - keep) + accountNumber.substring(accountNumber.length() - keep);
    }
}
