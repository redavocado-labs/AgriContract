package com.agricontract.reputation.infrastructure.persistence;

import com.agricontract.reputation.application.port.GovernanceActionStore;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcGovernanceActionStore implements GovernanceActionStore {
    private final JdbcTemplate jdbc;
    public JdbcGovernanceActionStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public LockTarget activeLock(UUID entryId) {
        var rows = jdbc.query("""
                SELECT entry_id,user_id FROM lock_entry l WHERE entry_id=? AND locked_until > UTC_TIMESTAMP(6)
                AND NOT EXISTS (SELECT 1 FROM lock_override_event o WHERE o.lock_entry_id=l.entry_id)
                """, (rs, n) -> new LockTarget(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2))),
                entryId.toString());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override public void propose(Action action) {
        jdbc.update("""
                INSERT INTO governance_action_request
                (request_id,action_type,lock_entry_id,target_user_id,status,reason,proposed_by,proposed_role,proposed_at)
                VALUES (?,?,?,?,'PROPOSED',?,?,'OPERATOR',UTC_TIMESTAMP(6))
                """, action.id().toString(), action.type(), action.target().entryId().toString(),
                action.target().userId().toString(), action.reason(), action.proposer().toString());
    }

    @Override public Action acquire(UUID actionId) {
        var rows = jdbc.query("""
                SELECT request_id,action_type,lock_entry_id,target_user_id,reason,proposed_by,status
                FROM governance_action_request WHERE request_id=? FOR UPDATE
                """, (rs, n) -> new Action(UUID.fromString(rs.getString(1)), rs.getString(2),
                rs.getString(3) == null ? null : new LockTarget(UUID.fromString(rs.getString(3)),
                        UUID.fromString(rs.getString(4))), rs.getString(5),
                UUID.fromString(rs.getString(6)), rs.getString(7)), actionId.toString());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override public void appendOverride(Action action, UUID arbitrator) {
        LockTarget current = activeLock(action.target().entryId());
        if (!action.target().equals(current)) throw new IllegalStateException("Lock is no longer active");
        jdbc.update("""
                INSERT INTO lock_override_event
                (event_id,lock_entry_id,override_type,reason,proposed_by,approved_by,created_at)
                VALUES (?,?,'UNLOCK_EARLY',?,?,?,UTC_TIMESTAMP(6))
                """, action.id().toString(), action.target().entryId().toString(), action.reason(),
                action.proposer().toString(), arbitrator.toString());
    }

    @Override public void decide(UUID actionId, String status, UUID arbitrator, Instant decidedAt) {
        int updated = jdbc.update("""
                UPDATE governance_action_request SET status=?,decided_by=?,decided_role='ARBITRATOR',decided_at=?
                WHERE request_id=? AND status='PROPOSED'
                """, status, arbitrator.toString(), LocalDateTime.ofInstant(decidedAt, ZoneOffset.UTC),
                actionId.toString());
        if (updated != 1) throw new IllegalStateException("Concurrent decision");
    }

    @Override public Instant now() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }
}
