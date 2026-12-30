package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationInvitationResponse;
import com.agricontract.user.domain.model.vo.OrganizationPermission;

import java.util.Set;
import java.util.UUID;

public interface InviteOrganizationMemberUseCase {
    OrganizationInvitationResponse execute(String actorId, UUID idempotencyKey, String email,
                                           Set<OrganizationPermission> permissions);
}
