package com.agricontract.user.domain.model.vo;

import java.util.EnumSet;
import java.util.Set;

public enum Role {
    SELLER,
    BUYER,
    ADMIN,
    INSPECTOR,
    OPERATOR,
    ARBITRATOR;

    private static final Set<Role> STAFF = EnumSet.of(ADMIN, INSPECTOR, OPERATOR, ARBITRATOR);

    // Staff accounts are created by an ADMIN and keep their role for life; self-registration only gives BUYER or
    // SELLER, so a trading account never becomes staff (user-service design §13, D141).
    public boolean isStaff() {
        return STAFF.contains(this);
    }
}
