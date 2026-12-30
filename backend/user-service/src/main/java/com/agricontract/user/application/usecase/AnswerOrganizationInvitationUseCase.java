package com.agricontract.user.application.usecase;

import java.util.UUID;

public interface AnswerOrganizationInvitationUseCase {
    void accept(String actorId, UUID idempotencyKey, String invitationId);

    void decline(String actorId, UUID idempotencyKey, String invitationId);
}
