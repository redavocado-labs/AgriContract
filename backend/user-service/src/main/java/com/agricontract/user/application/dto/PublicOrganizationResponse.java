package com.agricontract.user.application.dto;

import java.time.LocalDate;

// PublicOrganization: no members, documents, tax registry details or contacts. province stays null (no address yet).
public record PublicOrganizationResponse(String organizationId, String legalName, String organizationType,
                                         String tradingRole, String province, boolean verified,
                                         LocalDate verifiedSince) {
}
