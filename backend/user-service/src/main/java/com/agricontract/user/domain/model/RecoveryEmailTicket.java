package com.agricontract.user.domain.model;

import lombok.Getter;

import java.time.Instant;

// The new email of a recovery by phone, waiting for the code sent to it (design §14). One per account; a new one
// replaces it. phone is the number that proved the account: the ticket is void once the account has another one.
@Getter
public class RecoveryEmailTicket {
    private final String ticketId;
    private final String userId;
    private final String phone;
    private final String newEmail;
    private final String codeHash;
    private final Instant expiresAt;
    private int attemptsLeft;

    public RecoveryEmailTicket(String ticketId, String userId, String phone, String newEmail, String codeHash,
                               Instant expiresAt, int attemptsLeft) {
        this.ticketId = ticketId;
        this.userId = userId;
        this.phone = phone;
        this.newEmail = newEmail;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
        this.attemptsLeft = attemptsLeft;
    }

    public boolean isUsable(Instant now) {
        return attemptsLeft > 0 && now.isBefore(expiresAt);
    }

    public void recordWrongCode() {
        attemptsLeft = Math.max(0, attemptsLeft - 1);
    }
}
