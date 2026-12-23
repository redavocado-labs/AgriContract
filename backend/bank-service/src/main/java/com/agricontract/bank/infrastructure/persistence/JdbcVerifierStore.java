package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.application.dto.SystemLockAction;
import com.agricontract.bank.application.dto.VerifierLockRequest.Action;
import com.agricontract.bank.application.port.SystemLockStore;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
    public void activate(String reason, String verifierOrgId, UUID nonce, Instant now) {
        jdbc.update("INSERT INTO system_lock (status, reason, locked_by_org, locked_at, lock_nonce)"
                + " VALUES ('ACTIVE', ?, ?, ?, ?)", reason, verifierOrgId, Timestamp.from(now), nonce.toString());
    }

    @Override
    public void release(String reason, String verifierOrgId, UUID nonce, Instant now) {
        jdbc.update("""
                UPDATE system_lock SET status = 'RELEASED', released_at = ?, unlock_nonce = ?, unlock_reason = ?,
                                       unlocked_by_org = ?
                WHERE active_flag = 1
                """, Timestamp.from(now), nonce.toString(), reason, verifierOrgId);
    }

    @Override
    public List<SystemLockAction> history(int limit) {
        // The permanent row (id 1) was never locked: locked_at IS NULL leaves it out.
        return jdbc.query("""
                SELECT id, 'LOCKED' AS action, reason, locked_by_org AS org, locked_at AS occurred_at
                FROM system_lock WHERE locked_at IS NOT NULL
                UNION ALL
                SELECT id, 'UNLOCKED', unlock_reason, unlocked_by_org, released_at
                FROM system_lock WHERE released_at IS NOT NULL
                ORDER BY id DESC, action DESC LIMIT ?
                """, (rs, rowNum) -> new SystemLockAction(SystemLockAction.Type.valueOf(rs.getString("action")),
                rs.getString("reason"), rs.getString("org"), rs.getTimestamp("occurred_at").toInstant()), limit);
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
