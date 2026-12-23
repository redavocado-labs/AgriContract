package com.agricontract.escrow.domain.repository;

import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;

import java.util.List;

/** Plain reads over the legs, for the screens of #899. Never used to decide a payment: the bank ledger is the truth. */
public interface EscrowPositionRepository {

    /** Deposits first (buyer, seller), then the milestones by index. */
    List<EscrowPosition> findByContract(String contractId);

    /** The positions of every contract the user is a party to, their own and the other party's. */
    List<EscrowPosition> findByParticipant(String userId);

    /** Refused legs, oldest failure first; kind null for all three. */
    List<FailedMoneyLeg> findFailed(FailedMoneyLeg.Kind kind, int offset, int limit);

    long countFailed(FailedMoneyLeg.Kind kind);
}
