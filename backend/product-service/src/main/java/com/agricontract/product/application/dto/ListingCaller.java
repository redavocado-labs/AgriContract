package com.agricontract.product.application.dto;

import java.util.List;
import java.util.Objects;

/**
 * The gateway-authenticated principal calling a listing operation, with its Spring authorities as given (ROLE_
 * prefixed). The web layer passes it through; the use case works out the roles ({@link ReputationViewer#of}).
 */
public record ListingCaller(String userId, List<String> authorities) {
    public ListingCaller {
        Objects.requireNonNull(userId, "userId");
        authorities = List.copyOf(authorities);
    }
}
