package com.agricontract.contract.domain.model.history;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.time.Instant;
import java.util.Objects;

/**
 * A moment of the contract's timeline whose time no other table keeps (#1052). actor null: the system. milestoneIndex
 * and amount are null unless the moment is about one milestone's batch.
 */
public record ContractMoment(String contractId, Type type, SignerRole actor, Integer milestoneIndex, VndAmount amount,
                             Instant occurredAt) {
    public enum Type {
        WITHDRAWN,
        TERMINATED,
        SUPERSEDED,
        FUNDING_FAILED
    }

    public ContractMoment {
        Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /** How the contract itself ended. */
    public static ContractMoment ended(String contractId, Type type, SignerRole actor, Instant at) {
        return new ContractMoment(contractId, type, actor, null, null, at);
    }
}
