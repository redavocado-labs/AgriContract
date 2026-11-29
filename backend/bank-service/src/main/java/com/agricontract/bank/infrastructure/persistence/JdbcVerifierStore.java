package com.agricontract.bank.infrastructure.persistence;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

@Repository
@RequiredArgsConstructor
public class JdbcVerifierStore {
    private final JdbcTemplate jdbc;

    public void lockExclusively() {
        jdbc.queryForObject("SELECT id FROM system_lock WHERE id = 1 FOR UPDATE", Long.class);
    }

    public boolean hasKey(String fingerprint, byte[] encodedKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM verifier_public_key WHERE key_id = ? AND public_key = ?)",
                Boolean.class, fingerprint, encodedKey));
    }

    public void insertKey(String fingerprint, byte[] encodedKey, String orgId, Instant now) {
        jdbc.update("""
                INSERT INTO verifier_public_key (key_id, public_key, verifier_org_id, registered_at)
                VALUES (?, ?, ?, ?)
                """, fingerprint, encodedKey, orgId, Timestamp.from(now));
    }
}
