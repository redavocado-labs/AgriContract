package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ContractReadViews.TimelineEntry;
import com.agricontract.contract.application.port.ContractTimelineReader;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ContractReadAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** listContractTimeline (#1052): what happened on the contract from the offer on, oldest first. */
@Service
@RequiredArgsConstructor
public class ListContractTimelineUseCase {
    static final Set<String> STAFF = Set.of("ARBITRATOR", "OPERATOR");
    private static final Comparator<TimelineEntry> OLDEST_FIRST = Comparator.comparing(TimelineEntry::at)
            .thenComparing(TimelineEntry::type)
            .thenComparing(TimelineEntry::milestoneIndex, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ContractReadAccess access;
    private final ContractTimelineReader timeline;
    private final TransactionRunner transactions;

    public List<TimelineEntry> execute(String contractId, String actorId, Set<String> roles) {
        return transactions.inTransaction(() -> timeline.read(access.require(contractId, actorId, roles, STAFF))
                .stream().sorted(OLDEST_FIRST).toList());
    }
}
