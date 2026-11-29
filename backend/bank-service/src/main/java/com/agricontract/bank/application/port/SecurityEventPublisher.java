package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.VerifierLockRequest;

import java.time.Instant;

public interface SecurityEventPublisher {
    void lockChanged(VerifierLockRequest request, String verifierOrgId, Instant now);
}
