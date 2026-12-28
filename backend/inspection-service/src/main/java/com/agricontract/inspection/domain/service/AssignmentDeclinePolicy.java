package com.agricontract.inspection.domain.service;

import java.time.Instant;

public final class AssignmentDeclinePolicy {
    private AssignmentDeclinePolicy() {}

    public static boolean allowed(Instant endedAt, Instant freeCancelUntil, Instant now) {
        return endedAt == null && now.isBefore(freeCancelUntil);
    }
}
