package com.agricontract.user.application.usecase;

import java.util.UUID;

public interface RemoveOrganizationMemberUseCase {
    void execute(String actorId, UUID idempotencyKey, String memberUserId);
}
