package com.agricontract.user.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Another bank account for a verified organization, waiting for two OPERATORs (design §10.6c, requestProfileChange).
 * The holder name is the one the bank returned at the request. The legal name and the tax code cannot be changed yet
 * (#1141).
 */
public record OrganizationProfileChange(String changeId, String reviewId, String organizationId,
                                        String requestedByUserId, String bankCode, String bankAccountNumber,
                                        String bankAccountHolderName, Instant requestedAt) {
    public OrganizationProfileChange {
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(reviewId, "reviewId");
        Objects.requireNonNull(organizationId, "organizationId");
        Objects.requireNonNull(requestedByUserId, "requestedByUserId");
        Objects.requireNonNull(bankCode, "bankCode");
        Objects.requireNonNull(bankAccountNumber, "bankAccountNumber");
        Objects.requireNonNull(bankAccountHolderName, "bankAccountHolderName");
        Objects.requireNonNull(requestedAt, "requestedAt");
    }

    /** Last 4 digits only (D142). */
    public String maskedBankAccount() {
        return Organization.mask(bankAccountNumber);
    }
}
