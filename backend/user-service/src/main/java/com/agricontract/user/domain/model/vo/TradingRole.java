package com.agricontract.user.domain.model.vo;

import java.util.Optional;

// The one trading role of an organization; every member's realm role equals it (design §10.1).
public enum TradingRole {
    BUYER,
    SELLER;

    /** The trading role an account of this realm role trades under, empty for staff. */
    public static Optional<TradingRole> of(Role role) {
        return switch (role) {
            case BUYER -> Optional.of(BUYER);
            case SELLER -> Optional.of(SELLER);
            default -> Optional.empty();
        };
    }
}
