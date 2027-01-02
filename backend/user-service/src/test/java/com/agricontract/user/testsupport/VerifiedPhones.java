package com.agricontract.user.testsupport;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;

// D141: register needs a phone verified by SMS code. Integration tests that are not about the phone store a verified
// challenge directly and register with the returned number. The number is derived from userId, so it is unique.
public final class VerifiedPhones {
    private VerifiedPhones() {
    }

    public static String phoneFor(String userId) {
        return "849" + String.format("%08d", Math.floorMod(userId.hashCode(), 100_000_000));
    }

    public static String verifiedBeforeRegister(JdbcTemplate jdbcTemplate, String userId) {
        String phone = phoneFor(userId);
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update("""
                REPLACE INTO phone_verification_challenge
                    (user_id, phone, code_hash, sent_at, expires_at, attempts_left, verified_at)
                VALUES (?, ?, ?, ?, ?, 5, ?)
                """, userId, phone, "0".repeat(64), now, now, now);
        return phone;
    }
}
