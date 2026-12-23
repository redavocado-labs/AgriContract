package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.AuditedMilestone;

import java.time.Instant;
import java.util.List;

public interface AuditMilestoneReader {
    /** Contracts with a milestone record in [from, to), whether or not the ledger still has entries for them. */
    List<String> findContracts(Instant from, Instant to);

    List<AuditedMilestone> findMilestones(String contractId, Instant from, Instant to);
}
