package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.DeadLetterProposals;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcDeadLetterProposals implements DeadLetterProposals {
    private final JdbcTemplate jdbc;
    public JdbcDeadLetterProposals(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public void cancelForLockedStaff(String userId) {
        jdbc.update("INSERT INTO dead_letter_proposer_mutex (user_id) VALUES (?) ON DUPLICATE KEY UPDATE user_id=user_id", userId);
        var ids = jdbc.queryForList("SELECT dead_letter_id FROM dead_letter WHERE proposed_by=? AND status='PROPOSED' ORDER BY dead_letter_id", String.class, userId);
        for (String id : ids) {
            var rows = jdbc.queryForList("SELECT status, proposed_by, event_id FROM dead_letter WHERE dead_letter_id=? FOR UPDATE", id);
            if (rows.isEmpty()) continue;
            var row = rows.getFirst();
            if (!"PROPOSED".equals(row.get("status")) || !userId.equals(row.get("proposed_by"))) continue;
            jdbc.update("UPDATE dead_letter SET status='OPEN', proposed_by=NULL, proposed_at=NULL, last_reason='PROPOSER_LOCKED' WHERE dead_letter_id=?", id);
            jdbc.update("INSERT INTO dead_letter_action (action_id, dead_letter_id, action_type, actor_id, actor_role, event_id, reason, created_at) "
                    + "VALUES (?, ?, 'CANCELLED', NULL, 'SYSTEM', ?, 'PROPOSER_LOCKED', UTC_TIMESTAMP(6))", UUID.randomUUID().toString(), id, row.get("event_id"));
        }
    }
}
