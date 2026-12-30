package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ContractId;
import com.agricontract.product.domain.model.vo.ContractLifecycleEventType;

import java.util.UUID;

/**
 * Which contract lifecycle events were applied, looked up by contract: the orphan reaper, contract.created and
 * contract.signed need it.
 * Not the dedup store: the consumer claims the eventId in the shared processed_event table (#881).
 */
public interface ProcessedContractEventRepository {

    /** Commits with the caller's transaction. Recording the same eventId again keeps one row. */
    void record(UUID eventId, ContractLifecycleEventType eventType, ContractId contractId);

    /** Latest committed state (locking read), so a caller holding the reservation lock sees a just-committed event. */
    boolean hasRecorded(ContractId contractId, ContractLifecycleEventType eventType);
}
