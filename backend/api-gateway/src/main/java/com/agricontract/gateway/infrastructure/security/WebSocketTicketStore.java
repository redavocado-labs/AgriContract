package com.agricontract.gateway.infrastructure.security;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One-time websocket tickets (gateway design 2.1, D160). A browser cannot set Authorization on a websocket and the
 * Keycloak token never goes in a URL, so the caller trades its JWT for a ticket at POST /api/v1/ws-tickets and opens
 * the socket with ?ticket= within 30 seconds. Tickets live in this instance's memory only (one gateway instance,
 * design 8): a restart drops the unused ones and the browser asks again.
 */
@Component
public class WebSocketTicketStore {

    public static final Duration TTL = Duration.ofSeconds(30);
    private static final int TICKET_BYTES = 32;

    private final Map<String, Entry> tickets = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public WebSocketTicketStore(Clock clock) {
        this.clock = clock;
    }

    public Issued issue(GatewayIdentity identity) {
        Instant now = clock.instant();
        // Expired tickets nobody redeemed are dropped here, so the map never holds more than 30 seconds of issues.
        tickets.values().removeIf(entry -> !now.isBefore(entry.expiresAt()));
        byte[] bytes = new byte[TICKET_BYTES];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = now.plus(TTL);
        tickets.put(ticket, new Entry(identity, expiresAt));
        return new Issued(ticket, expiresAt);
    }

    /** The identity the ticket was issued for, once: the ticket is deleted whether or not it is still valid. */
    public Optional<GatewayIdentity> redeem(String ticket) {
        Entry entry = tickets.remove(ticket);
        if (entry == null || !clock.instant().isBefore(entry.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(entry.identity());
    }

    public record Issued(String ticket, Instant expiresAt) {
    }

    private record Entry(GatewayIdentity identity, Instant expiresAt) {
    }
}
