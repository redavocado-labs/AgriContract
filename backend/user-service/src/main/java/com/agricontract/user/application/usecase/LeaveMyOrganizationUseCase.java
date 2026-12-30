package com.agricontract.user.application.usecase;

import java.util.UUID;

public interface LeaveMyOrganizationUseCase {
    void execute(String userId, UUID idempotencyKey);
}
