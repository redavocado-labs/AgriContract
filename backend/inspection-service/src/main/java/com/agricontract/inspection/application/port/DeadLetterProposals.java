package com.agricontract.inspection.application.port;

import java.util.UUID;

public interface DeadLetterProposals {
    void cancelForLockedStaff(String userId, UUID eventId);
}
