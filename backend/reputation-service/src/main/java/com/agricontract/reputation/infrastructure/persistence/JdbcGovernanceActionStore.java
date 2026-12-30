package com.agricontract.reputation.infrastructure.persistence;

import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Conflict;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcGovernanceActionStore implements GovernanceActionStore {
    private final JdbcTemplate jdbc;
    public JdbcGovernanceActionStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public Decision decision(UUID commandId) {
        var rows = jdbc.query("SELECT action_id,status,actor_id,note FROM governance_decision_command WHERE command_id=?",
                (rs, n) -> new Decision(uuid(rs.getString(1)), rs.getString(2), uuid(rs.getString(3)), rs.getString(4)),
                commandId.toString());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override public void recordDecision(UUID commandId, Decision decision) {
        try {
            jdbc.update("INSERT INTO governance_decision_command (command_id,action_id,status,actor_id,note) VALUES (?,?,?,?,?)",
                    commandId.toString(), decision.actionId().toString(), decision.status(),
                    decision.actorId().toString(), decision.note());
        } catch (DuplicateKeyException duplicate) { throw new Conflict("Decision command identity already used"); }
    }

    @Override public LockTarget lock(UUID entryId) {
        var rows = jdbc.query("SELECT entry_id,user_id FROM lock_entry WHERE entry_id=?",
                (rs, n) -> new LockTarget(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2))),
                entryId.toString());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override public LockTarget activeLock(UUID entryId) {
        var rows = jdbc.query("""
                SELECT entry_id,user_id FROM lock_entry l WHERE entry_id=? AND locked_until > UTC_TIMESTAMP(6)
                AND NOT EXISTS (SELECT 1 FROM lock_override_event o WHERE o.lock_entry_id=l.entry_id)
                """, (rs, n) -> new LockTarget(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2))),
                entryId.toString());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override public void propose(Action action) {
        try { jdbc.update("""
                INSERT INTO governance_action_request
                (request_id,action_type,lock_entry_id,target_user_id,buyer_id,seller_id,status,reason,
                 proposed_by,proposed_role,proposed_at)
                VALUES (?,?,?,?,?,?,'PROPOSED',?,?,'OPERATOR',?)
                """, action.id().toString(), action.type(), string(action.lock() == null ? null : action.lock().entryId()),
                string(action.lock() == null ? null : action.lock().userId()),
                string(action.pair() == null ? null : action.pair().buyerId()),
                string(action.pair() == null ? null : action.pair().sellerId()),
                action.reason(), action.proposer().toString(), time(action.proposedAt()));
        } catch (DuplicateKeyException duplicate) { throw new Conflict("Target already has a proposed action"); }
    }

    @Override public Action acquire(UUID actionId) {
        var rows = jdbc.query("""
                SELECT request_id,action_type,lock_entry_id,target_user_id,buyer_id,seller_id,reason,
                       proposed_by,proposed_at,status,decided_by,decided_at,decision_note
                FROM governance_action_request WHERE request_id=? FOR UPDATE
                """, actionMapper(), actionId.toString());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override public boolean claimStaffEvent(UUID eventId) {
        try {
            jdbc.update("INSERT INTO governance_staff_event_receipt (event_id) VALUES (?)", eventId.toString());
            return true;
        } catch (DuplicateKeyException duplicate) { return false; }
    }

    @Override public void lockProposer(UUID proposer) {
        jdbc.update("INSERT INTO governance_proposer_mutex (user_id) VALUES (?) ON DUPLICATE KEY UPDATE user_id=user_id", proposer.toString());
    }

    @Override public List<Action> pendingByProposer(UUID proposer) {
        // Read candidates without taking secondary-index locks, then acquire the primary rows in
        // the same order as checker decisions. The proposer mutex excludes concurrent inserts.
        var ids = jdbc.queryForList("SELECT request_id FROM governance_action_request WHERE proposed_by=? AND status='PROPOSED' ORDER BY request_id",
                String.class, proposer.toString());
        var pending = new java.util.ArrayList<Action>();
        for (String id : ids) {
            var action = acquire(UUID.fromString(id));
            if (action != null && "PROPOSED".equals(action.status())) pending.add(action);
        }
        return pending;
    }

    @Override public void cancel(UUID actionId, Instant decidedAt) {
        int updated = jdbc.update("""
                UPDATE governance_action_request SET status='CANCELLED', decided_by=NULL, decided_role=NULL,
                    decision_note='PROPOSER_LOCKED', decided_at=? WHERE request_id=? AND status='PROPOSED'
                """, time(decidedAt), actionId.toString());
        if (updated != 1) throw new Conflict("Concurrent decision");
    }

    @Override public void cancelDeadLetterProposals(UUID proposer) {
        var ids = jdbc.queryForList("SELECT dead_letter_id FROM dead_letter WHERE proposed_by=? AND status='PROPOSED' ORDER BY dead_letter_id",
                String.class, proposer.toString());
        for (String id : ids) {
            var rows = jdbc.queryForList("SELECT status, proposed_by, event_id FROM dead_letter WHERE dead_letter_id=? FOR UPDATE", id);
            if (rows.isEmpty()) continue;
            var row = rows.getFirst();
            if (!"PROPOSED".equals(row.get("status")) || !proposer.toString().equals(row.get("proposed_by"))) continue;
            jdbc.update("UPDATE dead_letter SET status='OPEN', proposed_by=NULL, proposed_at=NULL, last_reason='PROPOSER_LOCKED' WHERE dead_letter_id=?", id);
            jdbc.update("INSERT INTO dead_letter_action (action_id, dead_letter_id, action_type, actor_id, actor_role, event_id, reason, created_at) "
                            + "VALUES (?, ?, 'CANCELLED', NULL, 'SYSTEM', ?, 'PROPOSER_LOCKED', UTC_TIMESTAMP(6))",
                    UUID.randomUUID().toString(), id, row.get("event_id"));
        }
    }

    @Override public void appendOverride(Action action, UUID arbitrator) {
        LockTarget current = activeLock(action.lock().entryId());
        if (!action.lock().equals(current)) throw new Conflict("Lock is no longer active");
        jdbc.update("""
                INSERT INTO lock_override_event
                (event_id,lock_entry_id,override_type,reason,proposed_by,approved_by,created_at)
                VALUES (?,?,'UNLOCK_EARLY',?,?,?,UTC_TIMESTAMP(6))
                """, action.id().toString(), action.lock().entryId().toString(), action.reason(),
                action.proposer().toString(), arbitrator.toString());
    }

    @Override public void decide(UUID actionId, String status, UUID arbitrator, String note, Instant decidedAt) {
        int updated = jdbc.update("""
                UPDATE governance_action_request SET status=?,decided_by=?,decided_role='ARBITRATOR',
                    decision_note=?,decided_at=?
                WHERE request_id=? AND status='PROPOSED'
                """, status, arbitrator.toString(), note, time(decidedAt),
                actionId.toString());
        if (updated != 1) throw new Conflict("Concurrent decision");
    }

    @Override public Page<Action> listActions(String status, UUID proposer, int page, int size) {
        String where = " WHERE (? IS NULL OR status=?) AND (? IS NULL OR proposed_by=?)";
        Object[] filter = {status, status, string(proposer), string(proposer)};
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM governance_action_request" + where, Long.class, filter);
        var rows = jdbc.query("""
                SELECT request_id,action_type,lock_entry_id,target_user_id,buyer_id,seller_id,reason,
                       proposed_by,proposed_at,status,decided_by,decided_at,decision_note
                FROM governance_action_request
                """ + where + " ORDER BY proposed_at DESC, request_id DESC LIMIT ? OFFSET ?",
                actionMapper(), status, status, string(proposer), string(proposer), size, page * size);
        return new Page<>(rows, page, size, total);
    }

    @Override public Page<ActiveLock> listActiveLocks(UUID userId, int page, int size) {
        String where = """
                WHERE l.locked_until > UTC_TIMESTAMP(6)
                  AND NOT EXISTS (SELECT 1 FROM lock_override_event o WHERE o.lock_entry_id=l.entry_id)
                  AND (? IS NULL OR l.user_id=?)
                """;
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM lock_entry l " + where,
                Long.class, string(userId), string(userId));
        var rows = jdbc.query("""
                SELECT l.entry_id,l.user_id,l.penalized_role,l.created_at,l.locked_until,l.remedy_decision_id,
                       (SELECT g.request_id FROM governance_action_request g
                        WHERE g.pending_lock_entry_id=l.entry_id) AS pending_action_id
                FROM lock_entry l
                """ + where + " ORDER BY l.created_at DESC,l.entry_id DESC LIMIT ? OFFSET ?",
                (rs, n) -> new ActiveLock(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)),
                        rs.getString(3), instant(rs.getObject(4, LocalDateTime.class)),
                        instant(rs.getObject(5, LocalDateTime.class)), uuid(rs.getString(6)), uuid(rs.getString(7))),
                string(userId), string(userId), size, page * size);
        return new Page<>(rows, page, size, total);
    }

    @Override public Instant now() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }
    private static RowMapper<Action> actionMapper() {
        return (rs, n) -> new Action(uuid(rs.getString(1)), rs.getString(2),
                rs.getString(3) == null ? null : new LockTarget(uuid(rs.getString(3)), uuid(rs.getString(4))),
                rs.getString(5) == null ? null : new PairTarget(uuid(rs.getString(5)), uuid(rs.getString(6))),
                rs.getString(7), uuid(rs.getString(8)), instant(rs.getObject(9, LocalDateTime.class)),
                rs.getString(10), uuid(rs.getString(11)), instant(rs.getObject(12, LocalDateTime.class)), rs.getString(13));
    }
    private static UUID uuid(String value) { return value == null ? null : UUID.fromString(value); }
    private static String string(UUID value) { return value == null ? null : value.toString(); }
    private static Instant instant(LocalDateTime value) { return value == null ? null : value.toInstant(ZoneOffset.UTC); }
    private static LocalDateTime time(Instant value) { return value == null ? null : LocalDateTime.ofInstant(value, ZoneOffset.UTC); }
}
