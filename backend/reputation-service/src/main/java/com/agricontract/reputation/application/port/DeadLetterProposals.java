package com.agricontract.reputation.application.port;

import java.util.UUID;

public interface DeadLetterProposals {
    void cancelForLockedStaff(UUID userId, UUID eventId);
}
