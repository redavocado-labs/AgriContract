package com.agricontract.inspection.application.port;

/** Serialize a caller's key and retain the successful decline reason in the lifecycle transaction. */
public interface AssignmentDeclineReceipts {
    record Receipt(String commissionId, String reason, boolean completed) {}
    Receipt claim(String inspectorId, String key, String commissionId, String reason);
    void complete(String inspectorId, String key);
}
