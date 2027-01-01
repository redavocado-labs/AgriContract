package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.eventing.deadletter.DeadLetters;
import com.agricontract.inspection.application.port.DeadLetterProposals;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcDeadLetterProposals implements DeadLetterProposals {
    private final DeadLetters deadLetters;
    public JdbcDeadLetterProposals(DeadLetters deadLetters) { this.deadLetters = deadLetters; }
    @Override public void cancelForLockedStaff(String userId, UUID eventId) {
        deadLetters.cancelProposalsOf(userId, eventId);
    }
}
