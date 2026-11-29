package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.application.dto.VerifierLockRequest.Action;
import com.agricontract.bank.application.port.SystemLockStore;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcVerifierStore implements SystemLockStore {
    private final JdbcTemplate jdbc;

    @Override
    public void lockExclusively() {
        jdbc.queryForObject("SELECT id FROM system_lock WHERE id = 1 FOR UPDATE", Long.class);
    }

    @Override
    public void lockForLedger() {
        // Multiple ledger commands can proceed together, but a lock transition waits for them to commit.
        jdbc.queryForObject("SELECT id FROM system_lock WHERE id = 1 FOR SHARE", Long.class);
    }

    @Override
    public boolean isActive() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM system_lock WHERE active_flag = 1)", Boolean.class));
    }

    @Override
    public boolean recordNonce(UUID nonce, Action action, Instant receivedAt) {
        try {
            jdbc.update("INSERT INTO verifier_nonce (nonce, action, received_at) VALUES (?, ?, ?)",
                    nonce.toString(), action.name(), Timestamp.from(receivedAt));
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public void activate(String reason, UUID nonce, Instant now) {
        jdbc.update("INSERT INTO system_lock (status, reason, locked_at, lock_nonce) VALUES ('ACTIVE', ?, ?, ?)",
                reason, Timestamp.from(now), nonce.toString());
    }

    @Override
    public void release(UUID nonce, Instant now) {
        jdbc.update("""
                UPDATE system_lock SET status = 'RELEASED', released_at = ?, unlock_nonce = ?
                WHERE active_flag = 1
                """, Timestamp.from(now), nonce.toString());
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
