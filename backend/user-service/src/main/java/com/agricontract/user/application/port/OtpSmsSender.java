package com.agricontract.user.application.port;

import java.time.Instant;

// Sends an SMS code through notification-service (sendOtpSms, D141). Throws VerificationSmsNotSentException unless
// the SMS provider accepted it.
public interface OtpSmsSender {
    enum Purpose { VERIFY_PHONE, RECOVER_ACCOUNT }

    void send(String requestId, String userId, String recipientPhone, String code, Instant expiresAt, Purpose purpose);
}
