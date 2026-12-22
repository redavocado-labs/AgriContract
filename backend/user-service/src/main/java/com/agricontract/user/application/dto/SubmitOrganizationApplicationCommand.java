package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// submitOrganizationApplication (OrganizationApplicationRequest); actorId is the authenticated principal.
public record SubmitOrganizationApplicationCommand(String actorId, UUID idempotencyKey, String taxCode,
                                                   OrganizationType organizationType, TradingRole tradingRole,
                                                   ApplicantCapacity applicantCapacity, List<String> documentIds,
                                                   boolean confirmedTaxLookup, String legalRepresentativeName,
                                                   String legalRepresentativeContact,
                                                   Set<OrganizationPermission> requestedPermissions,
                                                   LocalDate authorizationExpiresOn, String bankCode,
                                                   String bankAccountNumber, boolean confirmedBankAccount) {
}
