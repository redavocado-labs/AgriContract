package com.agricontract.user.application.dto;

import java.util.UUID;

public record DecideAccountRecoveryCommand(String actorId, UUID idempotencyKey, String requestId, boolean approve,
                                           String reason) {
}
