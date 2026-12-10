package com.agricontract.audit.application.port;

/** The scheduled chain check's notices; must join the caller's transaction (outbox). */
public interface AuditNotificationPublisher {

    void digest(String recordHash);

    void chainBroken(String recordId, String reason);
}
