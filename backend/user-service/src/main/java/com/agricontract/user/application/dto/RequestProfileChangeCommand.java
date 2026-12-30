package com.agricontract.user.application.dto;

import java.util.UUID;

public record RequestProfileChangeCommand(String actorId, UUID idempotencyKey, String bankCode,
                                          String accountNumber) {
}
