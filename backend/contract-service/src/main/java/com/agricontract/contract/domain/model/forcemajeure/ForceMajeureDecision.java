package com.agricontract.contract.domain.model.forcemajeure;

import com.agricontract.contract.domain.model.consent.SignerRole;

/** D127 (#244): the ARBITRATOR approves or rejects a force majeure claim exactly as filed. */
public enum ForceMajeureDecision {
    APPROVED,
    REJECTED;

    /** The party the decision goes against, who may contest it once: the buyer on an approval, the seller on a rejection. */
    public SignerRole contester() {
        return this == APPROVED ? SignerRole.BUYER : SignerRole.SELLER;
    }
}
