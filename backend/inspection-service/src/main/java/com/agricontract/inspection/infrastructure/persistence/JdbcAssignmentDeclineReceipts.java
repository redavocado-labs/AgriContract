package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.AssignmentDeclineReceipts;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcAssignmentDeclineReceipts implements AssignmentDeclineReceipts {
    private final JdbcTemplate jdbc;
    public JdbcAssignmentDeclineReceipts(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public Receipt claim(String inspectorId, String key, String commissionId, String reason) {
        // The unique-key write serializes same-key requests, even when they target different milestones.
        jdbc.update("""
                INSERT INTO level1_5_assignment_decline_receipt(inspector_id,idempotency_key,commission_id,reason)
                VALUES (?,?,?,?) ON DUPLICATE KEY UPDATE idempotency_key=idempotency_key
                """, inspectorId, key, commissionId, reason);
        return jdbc.queryForObject("""
                SELECT commission_id,reason,completed_at FROM level1_5_assignment_decline_receipt
                WHERE inspector_id=? AND idempotency_key=? FOR UPDATE
                """, (rs, row) -> new Receipt(rs.getString("commission_id"), rs.getString("reason"),
                rs.getTimestamp("completed_at") != null), inspectorId, key);
    }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public void complete(String inspectorId, String key) {
        if (jdbc.update("""
                UPDATE level1_5_assignment_decline_receipt SET completed_at=CURRENT_TIMESTAMP(6)
                WHERE inspector_id=? AND idempotency_key=? AND completed_at IS NULL
                """, inspectorId, key) != 1) throw new IllegalStateException("Missing decline receipt");
    }
}
