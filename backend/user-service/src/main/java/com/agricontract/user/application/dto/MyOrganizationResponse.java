package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

// MyOrganization. address, lockedUntil (the organization's reputation lock) and taxVerification stay null until their
// sources exist (#842 Casso; reputation per organization).
public record MyOrganizationResponse(String organizationId, String legalName, String taxCode,
                                     String organizationType, String tradingRole, String status, String address,
                                     String maskedBankAccount, Instant lockedUntil, String legalRepresentativeName,
                                     boolean legalRepresentativeHasAccount, boolean isLegalRepresentative,
                                     List<String> myPermissions, Instant myAuthorizationExpiresAt,
                                     int signersInEffect, Object taxVerification) {
}
