package com.agricontract.rfq.application.dto;

import java.util.Set;
import java.util.UUID;

/** The caller as the gateway names it (X-User-Id, X-User-Role); correlationId from X-Correlation-Id, may be null. */
public record Actor(UUID userId, Set<String> roles, String correlationId) {
    public Actor {
        roles = Set.copyOf(roles);
    }
}
