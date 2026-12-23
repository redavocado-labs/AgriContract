package com.agricontract.user.testsupport;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

// verifyUser needs a READY BUSINESS_LICENSE (#748); integration tests that verify a profile insert one directly.
public final class KycDocumentFixtures {

    private KycDocumentFixtures() {
    }

    public static String insertReadyBusinessLicense(JdbcTemplate jdbc, String userId) {
        return insertReady(jdbc, userId, "BUSINESS_LICENSE");
    }

    // An AUTHORIZED_PERSON's organization application needs one (#836).
    public static String insertReadyAuthorizationLetter(JdbcTemplate jdbc, String userId) {
        return insertReady(jdbc, userId, "AUTHORIZATION_LETTER");
    }

    private static String insertReady(JdbcTemplate jdbc, String userId, String type) {
        String documentId = UUID.randomUUID().toString();
        Timestamp now = Timestamp.from(Instant.parse("2026-10-01T00:00:00Z"));
        jdbc.update("""
                INSERT INTO kyc_document (document_id, user_id, type, status, content_type, size_bytes,
                                          idempotency_key, uploaded_at, scanned_at)
                VALUES (?, ?, ?, 'READY', 'application/pdf', 1024, ?, ?, ?)
                """, documentId, userId, type, UUID.randomUUID().toString(), now, now);
        return documentId;
    }
}
