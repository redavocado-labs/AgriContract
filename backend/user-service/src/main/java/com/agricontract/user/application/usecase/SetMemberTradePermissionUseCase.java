package com.agricontract.user.application.usecase;

import java.util.UUID;

public interface SetMemberTradePermissionUseCase {
    void execute(String actorId, UUID idempotencyKey, String memberUserId, boolean granted);
}
