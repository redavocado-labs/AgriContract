package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.AuditedMilestone;

import java.time.Instant;
import java.util.List;

public interface AuditMilestoneReader {
    List<AuditedMilestone> findMilestones(String contractId, Instant from, Instant to);

    class Unavailable extends RuntimeException {
        public Unavailable(String reason) {
            super(reason);
        }
    }
}
