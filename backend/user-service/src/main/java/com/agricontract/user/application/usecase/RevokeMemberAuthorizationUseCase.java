package com.agricontract.user.application.usecase;

import com.agricontract.user.domain.model.vo.OrganizationPermission;

import java.util.Set;
import java.util.UUID;

public interface RevokeMemberAuthorizationUseCase {
    void execute(String actorId, UUID idempotencyKey, String memberUserId, Set<OrganizationPermission> permissions,
                 String reason);
}
