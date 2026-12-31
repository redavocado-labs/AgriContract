package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.PhoneVerificationChallenge;
import com.agricontract.user.domain.model.RecoveryEmailTicket;

import java.time.Instant;
import java.util.Optional;

// Codes of a recovery by phone (design §14): the SMS code per account, then the ticket for the new email.
public interface PhoneRecoveryRepository {

    // SELECT ... FOR UPDATE. Lock the profile first. Caller's transaction, like every write here.
    Optional<PhoneVerificationChallenge> lockChallenge(String userId);

    void saveChallenge(PhoneVerificationChallenge challenge);

    void deleteChallenge(String userId);

    // Ends the challenge whose SMS could not be sent; a newer one (another code) is not touched.
    void expireChallengeIfCode(String userId, String codeHash, Instant now);

    // Insert or replace: an account has at most one ticket.
    void saveTicket(RecoveryEmailTicket ticket);

    // The account a ticket belongs to, without a lock.
    Optional<String> userIdOfTicket(String ticketId);

    Optional<RecoveryEmailTicket> lockTicket(String ticketId);

    void updateAttempts(RecoveryEmailTicket ticket);

    void deleteTicket(String userId);
}
