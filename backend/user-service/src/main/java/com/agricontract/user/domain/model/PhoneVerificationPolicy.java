package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.PhoneVerificationConflictException;

import java.time.Duration;
import java.time.Instant;

// Design §14 reuses the email OTP rules (§4.4): a code lives expirySeconds, allows maxAttempts wrong guesses, and a
// new one waits resendCooldownSeconds. Separate values so SMS cost can be tuned without touching email.
public record PhoneVerificationPolicy(long expirySeconds, int maxAttempts, long resendCooldownSeconds) {

    public PhoneVerificationPolicy {
        if (expirySeconds <= 0 || maxAttempts <= 0 || resendCooldownSeconds < 0) {
            throw new IllegalArgumentException("Phone verification expiry and attempts must be positive, cooldown >= 0");
        }
    }

    // previous: the challenge being replaced, or null. An expired one does not hold the cooldown: that is also how a
    // challenge whose SMS could not be sent ends, so the user can ask again at once.
    public void ensureCanResend(PhoneVerificationChallenge previous, Instant now) {
        if (previous == null || resendCooldownSeconds == 0 || previous.isExpired(now)) {
            return;
        }
        Instant allowedAt = previous.getSentAt().plusSeconds(resendCooldownSeconds);
        if (now.isBefore(allowedAt)) {
            long wait = Math.max(1, Duration.between(now, allowedAt).toSeconds());
            throw new PhoneVerificationConflictException(PhoneVerificationConflictException.RESEND_TOO_SOON,
                    "A code was sent less than " + resendCooldownSeconds + "s ago; try again in " + wait + "s");
        }
    }
}
