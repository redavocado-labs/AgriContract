package com.agricontract.user.infrastructure.verification;

import org.springframework.boot.context.properties.ConfigurationProperties;

// SMS code rules (D141). The code hash uses the email verification pepper (one HmacVerificationCodes bean).
@ConfigurationProperties(prefix = "user.phone-verification")
public record PhoneVerificationProperties(long expirySeconds, int maxAttempts, long resendCooldownSeconds) {
}
