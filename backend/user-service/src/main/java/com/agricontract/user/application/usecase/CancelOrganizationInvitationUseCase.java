package com.agricontract.user.application.usecase;

import java.util.UUID;

public interface CancelOrganizationInvitationUseCase {
    void execute(String actorId, UUID idempotencyKey, String invitationId);
}
