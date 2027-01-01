package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.RecoveryContactTicket;

import java.time.Instant;
import java.util.Optional;

// Tickets of the confirmed new contacts of a papers request (design §14, D182).
public interface RecoveryContactRepository {
    // Caller's transaction, like every write here.
    void insert(RecoveryContactTicket ticket);

    // When a code last went to this email or phone, among the tickets still open at now.
    Optional<Instant> lastSentTo(String email, String phone, Instant now);

    // Without a lock.
    Optional<RecoveryContactTicket> findById(String ticketId);

    // SELECT ... FOR UPDATE.
    Optional<RecoveryContactTicket> lockById(String ticketId);

    // Attempts, confirmation and end.
    void update(RecoveryContactTicket ticket);

    void delete(String ticketId);

    int deleteExpired(Instant now);
}
