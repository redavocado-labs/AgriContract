package com.agricontract.bank.application.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record VerifierLockRequest(String keyId, Map<String, String> signedPayload, String signature,
                                  Action action, Instant timestamp, UUID nonce) {

    public enum Action {
        LOCK, UNLOCK
    }

    public String reason() {
        return signedPayload.get("reason");
    }
}
