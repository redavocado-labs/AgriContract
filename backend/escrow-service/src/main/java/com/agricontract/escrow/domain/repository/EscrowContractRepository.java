package com.agricontract.escrow.domain.repository;

import com.agricontract.escrow.domain.model.EscrowContract;

import java.util.List;

/** escrow_contract (V17). The insert needs the caller's transaction. */
public interface EscrowContractRepository {

    void insert(EscrowContract contract);

    /**
     * Contracts the user is a party to and where an ACCEPTED decision has a forfeiture, penalty or damages leg paid to
     * the other party; plain read.
     */
    List<String> findWithSeizurePaidToOther(String userId);
}
