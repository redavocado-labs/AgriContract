package com.agricontract.user.domain.model.vo;

// What the account trades as, declared at registration (contract businessType).
public enum BusinessType {
    COMPANY, COOPERATIVE, HOUSEHOLD, INDIVIDUAL;

    public boolean needsTaxCode() {
        return this == COMPANY || this == COOPERATIVE;
    }
}
