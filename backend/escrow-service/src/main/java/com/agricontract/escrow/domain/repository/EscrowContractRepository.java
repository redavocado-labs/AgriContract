package com.agricontract.escrow.domain.repository;

import com.agricontract.escrow.domain.model.EscrowContract;

import java.util.List;
import java.util.Optional;

/** escrow_contract (V17). The insert needs the caller's transaction. */
public interface EscrowContractRepository {

    void insert(EscrowContract contract);

    Optional<EscrowContract> find(String contractId);

    /** Ids of the contracts where the user is the seller. */
    List<String> findIdsBySeller(String userId);

    /**
     * Contracts the user is a party to and where an ACCEPTED decision has a forfeiture, penalty or damages leg paid to
     * the other party; plain read.
     */
    List<String> findWithSeizurePaidToOther(String userId);
}
