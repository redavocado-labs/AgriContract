package com.agricontract.user.domain.model;

import lombok.Getter;

import java.time.Instant;

// One code per user for the onboarding phone (design §14, D141); a new request replaces it. Only the keyed hash of the
// code is kept. The phone is verified before the profile exists, so verifiedAt marks a right code and register copies
// the phone onto the profile. A verified challenge proves this phone only: register with another number is refused.
@Getter
public class PhoneVerificationChallenge {
    private final String userId;
    private final String phone;
    private final String codeHash;
    private final Instant sentAt;
    private final Instant expiresAt;
    private int attemptsLeft;
    private Instant verifiedAt;

    public PhoneVerificationChallenge(String userId, String phone, String codeHash, Instant sentAt,
                                      Instant expiresAt, int attemptsLeft, Instant verifiedAt) {
        if (userId == null || phone == null || codeHash == null || sentAt == null || expiresAt == null) {
            throw new IllegalArgumentException("Phone verification challenge fields must not be null");
        }
        this.userId = userId;
        this.phone = phone;
        this.codeHash = codeHash;
        this.sentAt = sentAt;
        this.expiresAt = expiresAt;
        this.attemptsLeft = attemptsLeft;
        this.verifiedAt = verifiedAt;
    }

    public static PhoneVerificationChallenge issue(String userId, String phone, String codeHash, Instant now,
                                                   PhoneVerificationPolicy policy) {
        return new PhoneVerificationChallenge(userId, phone, codeHash, now,
                now.plusSeconds(policy.expirySeconds()), policy.maxAttempts(), null);
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean isExhausted() {
        return attemptsLeft <= 0;
    }

    public boolean isVerified() {
        return verifiedAt != null;
    }

    // True when this challenge proves the phone given at register.
    public boolean proves(String registeredPhone) {
        return isVerified() && phone.equals(registeredPhone);
    }

    public void recordWrongCode() {
        attemptsLeft = Math.max(0, attemptsLeft - 1);
    }

    public void markVerified(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("Phone verification time must not be null");
        }
        this.verifiedAt = now;
    }
}
