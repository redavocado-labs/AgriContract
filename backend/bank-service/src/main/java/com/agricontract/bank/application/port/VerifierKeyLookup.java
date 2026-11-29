package com.agricontract.bank.application.port;

import java.security.PublicKey;
import java.util.Optional;

public interface VerifierKeyLookup {
    Optional<VerifierKey> find(String fingerprint);

    record VerifierKey(PublicKey publicKey, String orgId) {}
}
