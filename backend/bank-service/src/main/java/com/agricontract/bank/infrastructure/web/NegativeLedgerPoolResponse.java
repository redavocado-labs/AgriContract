package com.agricontract.bank.infrastructure.web;

import com.agricontract.bank.domain.model.FundType;
import com.agricontract.bank.domain.model.NegativeLedgerPool;

public record NegativeLedgerPoolResponse(String contractId, FundType fundType, String milestoneId, String balance) {

    static NegativeLedgerPoolResponse from(NegativeLedgerPool pool) {
        return new NegativeLedgerPoolResponse(pool.contractId(), pool.fundType(), pool.milestoneId(),
                pool.balance().toPlainString());
    }
}
