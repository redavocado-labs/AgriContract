package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.history.ContractMoment;

/** contract_moment (V42): append-only, read by the timeline. */
public interface ContractMomentRepository {
    /** Inside the transaction that makes the moment happen. */
    void append(ContractMoment moment);
}
