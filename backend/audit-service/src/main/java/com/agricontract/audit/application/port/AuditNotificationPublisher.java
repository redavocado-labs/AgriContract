package com.agricontract.audit.application.port;

/** The scheduled chain check's notices; must join the caller's transaction (outbox). */
public interface AuditNotificationPublisher {

    void digest(String recordHash);

    void chainBroken(String recordId, String reason);

    /**
     * Hash-chain §4.7 (D154): the PDF signing key this instance is configured with is not the one the chain
     * registered. {@code recordId} and {@code registeredFingerprint} are null when the chain holds no readable
     * registration.
     */
    void signingKeyMismatch(String reason, String recordId, String registeredFingerprint,
                            String configuredFingerprint);
}
