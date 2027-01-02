package com.agricontract.user.domain.model;

import lombok.Getter;

import java.time.Duration;
import java.time.Instant;

// The new email and phone of a recovery by papers (design §14, D182). Both codes must be right; the ticket then carries
// one request within an hour. It belongs to no account: the sender cannot sign in, and nothing is looked up.
@Getter
public class RecoveryContactTicket {
    public static final Duration USABLE_FOR = Duration.ofHours(1);

    private final String ticketId;
    private final String newEmail;
    private final String newPhone;
    private final String emailCodeHash;
    private final String phoneCodeHash;
    private final Instant sentAt;
    private Instant expiresAt;
    private int attemptsLeft;
    private Instant confirmedAt;

    public RecoveryContactTicket(String ticketId, String newEmail, String newPhone, String emailCodeHash,
                                 String phoneCodeHash, Instant sentAt, Instant expiresAt, int attemptsLeft,
                                 Instant confirmedAt) {
        this.ticketId = ticketId;
        this.newEmail = newEmail;
        this.newPhone = newPhone;
        this.emailCodeHash = emailCodeHash;
        this.phoneCodeHash = phoneCodeHash;
        this.sentAt = sentAt;
        this.expiresAt = expiresAt;
        this.attemptsLeft = attemptsLeft;
        this.confirmedAt = confirmedAt;
    }

    public boolean isConfirmable(Instant now) {
        return confirmedAt == null && attemptsLeft > 0 && now.isBefore(expiresAt);
    }

    public boolean isUsable(Instant now) {
        return confirmedAt != null && now.isBefore(expiresAt);
    }

    public void recordWrongCodes() {
        attemptsLeft = Math.max(0, attemptsLeft - 1);
    }

    public void confirm(Instant now) {
        if (!isConfirmable(now)) {
            throw new IllegalStateException("The recovery contact ticket cannot be confirmed");
        }
        this.confirmedAt = now;
        this.expiresAt = now.plus(USABLE_FOR);
    }
}
