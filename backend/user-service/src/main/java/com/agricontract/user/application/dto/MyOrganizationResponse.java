package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

// MyOrganization. address and taxVerification stay null until the Casso lookup (#842). lockedUntil: the
// organization's reputation lock.
public record MyOrganizationResponse(String organizationId, String legalName, String taxCode,
                                     String organizationType, String tradingRole, String status, String address,
                                     String maskedBankAccount, Instant lockedUntil, String legalRepresentativeName,
                                     boolean legalRepresentativeHasAccount, boolean isLegalRepresentative,
                                     List<String> myPermissions, Instant myAuthorizationExpiresAt,
                                     int signersInEffect, Object taxVerification) {
}
