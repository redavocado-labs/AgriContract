package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.OrganizationPermission;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

public record SubmitOrganizationAuthorizationCommand(String actorId, UUID idempotencyKey, String memberUserId,
                                                     Set<OrganizationPermission> permissions, String documentId,
                                                     String letterNumber, LocalDate expiresOn) {
}
