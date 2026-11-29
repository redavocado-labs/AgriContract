package com.agricontract.reputation.application.port;

import java.time.Instant;
import java.util.UUID;

public interface GovernanceEventPublisher {
    void recorded(GovernanceActionStore.Action action, String stage, UUID arbitrator, String note, Instant occurredAt);
    void riskCleared(GovernanceActionStore.Action action, UUID arbitrator, Instant occurredAt);
}
