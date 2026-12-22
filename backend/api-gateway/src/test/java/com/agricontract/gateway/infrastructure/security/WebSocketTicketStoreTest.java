package com.agricontract.gateway.infrastructure.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class WebSocketTicketStoreTest {

    private static final GatewayIdentity BUYER = new GatewayIdentity("user-123", "BUYER", "1766390400");

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-22T08:00:00Z"));
    private final WebSocketTicketStore store = new WebSocketTicketStore(new Clock() {
        @Override
        public Instant instant() {
            return now.get();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    });

    @Test
    void ticketIsRandomUrlSafe_andExpiresThirtySecondsAfterIssue() {
        WebSocketTicketStore.Issued first = store.issue(BUYER);
        WebSocketTicketStore.Issued second = store.issue(BUYER);

        assertThat(first.ticket()).hasSizeBetween(32, 128).matches("[A-Za-z0-9_-]+");
        assertThat(first.ticket()).isNotEqualTo(second.ticket());
        assertThat(first.expiresAt()).isEqualTo(Instant.parse("2026-12-22T08:00:30Z"));
    }

    @Test
    void ticketRedeemsOnce() {
        String ticket = store.issue(BUYER).ticket();

        assertThat(store.redeem(ticket)).contains(BUYER);
        assertThat(store.redeem(ticket)).isEmpty();
    }

    @Test
    void ticketIsValidUntilJustBeforeThirtySeconds() {
        String valid = store.issue(BUYER).ticket();
        String expired = store.issue(BUYER).ticket();

        now.set(now.get().plusSeconds(30).minusMillis(1));
        assertThat(store.redeem(valid)).contains(BUYER);
        now.set(now.get().plusMillis(1));
        assertThat(store.redeem(expired)).isEmpty();
    }

    @Test
    void unknownTicketIsRefused() {
        assertThat(store.redeem("never-issued")).isEmpty();
    }

    @Test
    void expiredTicketsAreDroppedOnTheNextIssue() {
        String old = store.issue(BUYER).ticket();
        now.set(now.get().plusSeconds(31));
        store.issue(BUYER);

        now.set(now.get().minusSeconds(31));
        assertThat(store.redeem(old)).as("dropped, so not valid even if the clock went back").isEmpty();
    }
}
