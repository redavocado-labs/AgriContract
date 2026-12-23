package com.agricontract.bank.application.dto;

import java.time.Instant;

/** One change of the emergency system lock by the External Verifier. */
public record SystemLockAction(Type action, String reason, String verifierOrgId, Instant occurredAt) {

    public enum Type {
        LOCKED, UNLOCKED
    }
}
