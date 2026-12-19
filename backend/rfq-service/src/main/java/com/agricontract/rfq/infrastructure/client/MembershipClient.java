package com.agricontract.rfq.infrastructure.client;

import com.agricontract.rfq.application.dto.Membership;
import com.agricontract.rfq.application.port.MembershipPort;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * user-service getOrganizationMembershipInternal (D132), asked fresh on every request: a member removed or
 * suspended loses access at once. Field by field: anything unexpected is a dependency failure, never a membership.
 */
public class MembershipClient implements MembershipPort {

    private static final Set<String> ROLES = Set.of("BUYER", "SELLER");
    private static final Set<String> STATUSES = Set.of("PENDING_REVIEW", "VERIFIED", "REJECTED", "SUSPENDED");

    private final InternalHttp http;

    public MembershipClient(InternalHttp http) {
        this.http = http;
    }

    @Override
    public Optional<Membership> find(UUID userId) {
        return http.get("/internal/v1/organizations/members/{userId}", userId).map(body -> parse(body, userId));
    }

    private Membership parse(JsonNode b, UUID userId) {
        try {
            if (!b.isObject() || !UUID.fromString(b.path("userId").asText()).equals(userId)
                    || !ROLES.contains(b.path("tradingRole").asText())
                    || !STATUSES.contains(b.path("organizationStatus").asText())
                    || !b.path("permissions").isArray() || !b.path("suspended").isBoolean()) {
                throw http.invalid();
            }
            Set<String> permissions = new HashSet<>();
            b.get("permissions").forEach(p -> permissions.add(p.asText()));
            JsonNode locked = b.get("lockedUntil");
            Instant lockedUntil = locked == null || locked.isNull() ? null : Instant.parse(locked.asText());
            JsonNode name = b.get("organizationName");
            return new Membership(userId, UUID.fromString(b.get("organizationId").asText()),
                    name == null || name.isNull() ? null : name.asText(), b.get("tradingRole").asText(),
                    b.get("organizationStatus").asText(), lockedUntil, permissions, b.get("suspended").asBoolean());
        } catch (IllegalArgumentException | DateTimeParseException | NullPointerException e) {
            throw http.invalid();
        }
    }
}
