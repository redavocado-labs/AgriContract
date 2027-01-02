package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.PhoneVerificationChallenge;

import java.time.Instant;
import java.util.Optional;

public interface PhoneVerificationChallengeRepository {
    // Locking read of the user's challenge row (SELECT ... FOR UPDATE), so it returns the latest committed
    // attempts_left. With no row InnoDB takes only a gap lock; a first request that races another first request fails
    // on the primary key instead. Callers that have a profile lock it first, in the order profile -> challenge.
    // Must run inside a transaction.
    Optional<PhoneVerificationChallenge> findByUserIdForUpdate(String userId);

    Optional<PhoneVerificationChallenge> findByUserId(String userId);

    // Insert or replace: a user has at most one challenge.
    void save(PhoneVerificationChallenge challenge);

    void deleteByUserId(String userId);

    // Ends the challenge whose code could not be sent. Matches on codeHash so a newer challenge is never touched.
    void expireIfCode(String userId, String codeHash, Instant now);
}
