package com.agricontract.contract.application.dto;

import java.util.UUID;

/** POST .../termination/mutual/propose and .../confirm (D105): the caller and the Idempotency-Key; empty body. */
public record MutualTerminationCommand(String contractId, String actorId, UUID idempotencyKey) {
}
