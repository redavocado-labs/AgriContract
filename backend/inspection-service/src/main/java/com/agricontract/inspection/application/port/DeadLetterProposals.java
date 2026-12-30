package com.agricontract.inspection.application.port;

public interface DeadLetterProposals {
    void cancelForLockedStaff(String userId);
}
