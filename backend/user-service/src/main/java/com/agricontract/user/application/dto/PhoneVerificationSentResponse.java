package com.agricontract.user.application.dto;

import java.time.Instant;

// OtpSent (sendPhoneVerificationCode).
public record PhoneVerificationSentResponse(Instant expiresAt) {
}
