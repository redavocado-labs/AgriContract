package com.agricontract.product.application.dto;

import java.util.List;
import java.util.Objects;

/**
 * The signed-in user searching listings. Only a signed-in viewer sees seller reputation (reputation design §6.2).
 * The viewer is never forwarded: product-service reads reputation-service as itself (internal batch endpoint).
 */
public record ReputationViewer(String userId, List<String> roles) {
    private static final String ROLE_PREFIX = "ROLE_";

    /** @return null for an anonymous caller (null) or one without any role */
    public static ReputationViewer of(ListingCaller caller) {
        if (caller == null) {
            return null;
        }
        List<String> roles = caller.authorities().stream()
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .toList();
        return roles.isEmpty() ? null : new ReputationViewer(caller.userId(), roles);
    }

    public boolean isBuyer() {
        return roles.contains("BUYER");
    }

    public boolean isOperator() {
        return roles.contains("OPERATOR");
    }

    public ReputationViewer {
        Objects.requireNonNull(userId, "userId");
        roles = List.copyOf(roles);
        if (userId.isBlank() || roles.isEmpty()) {
            throw new IllegalArgumentException("a viewer needs an id and at least one role");
        }
    }
}
