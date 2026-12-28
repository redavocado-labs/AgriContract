package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.Level2CommissionQuery;
import com.agricontract.inspection.application.dto.Level2Operations.CommissionDetails;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.List;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commission;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commissions;
import java.sql.Timestamp;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcLevel2Commissions implements Commissions, Level2CommissionQuery {
    private final JdbcTemplate jdbc;
    public JdbcLevel2Commissions(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public boolean hasOpen(String contract, String milestone) {
        return !jdbc.queryForList("SELECT commission_id FROM level2_inspection_commission WHERE contract_id=? AND milestone_id=? AND open_slot=1",
                contract, milestone).isEmpty();
    }
    @Override public boolean insertIfAbsent(Commission c) {
        var r = c.request();
        try {
            jdbc.update("""
                    INSERT INTO level2_inspection_commission
                    (commission_id,contract_id,milestone_id,breach_case_id,org,buyer_id,seller_id,
                    issue_type,contested_by_role,initiated_by_actor_id,request_event_id,status,requested_at,report_due_at,request_email)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,'REQUESTED',?,?,?)
                    """, c.id(), r.contractId(), r.milestoneId(), r.breachCaseId(), r.org(), r.buyerId(), r.sellerId(),
                    r.issueType(), r.contestedByRole(), r.initiatedByActorId(), r.eventId(),
                    Timestamp.from(r.requestedAt()), Timestamp.from(c.reportDueAt()), c.requestEmail());
            return true;
        } catch (DuplicateKeyException duplicate) {
            // The unique open slot serializes concurrent commands with distinct event IDs.
            if (hasOpen(r.contractId(), r.milestoneId())) return false;
            throw duplicate;
        }
    }

    @Override public Optional<CommissionDetails> latest(String contract, String milestone) {
        return jdbc.query("""
                SELECT * FROM level2_inspection_commission WHERE contract_id=? AND milestone_id=?
                ORDER BY requested_at DESC,commission_id DESC LIMIT 1
                """, this::details, contract, milestone).stream().findFirst();
    }
    @Override public List<CommissionDetails> list(String status, String q) {
        // LOCATE treats %, _ and backslashes literally; the query is never SQL syntax.
        return jdbc.query("""
                SELECT * FROM level2_inspection_commission
                WHERE (? IS NULL OR status=?)
                  AND (? IS NULL OR LOCATE(LOWER(?), LOWER(commission_id)) > 0
                    OR LOCATE(LOWER(?), LOWER(contract_id)) > 0
                    OR LOCATE(LOWER(?), LOWER(org)) > 0
                    OR LOCATE(LOWER(?), LOWER(intake_case_id)) > 0)
                ORDER BY requested_at DESC, commission_id DESC
                """, this::details, status, status, q, q, q, q, q);
    }
    private CommissionDetails details(ResultSet row, int index) throws SQLException {
        var confirmed = row.getTimestamp("confirmed_at");
        return new CommissionDetails(row.getString("commission_id"), row.getString("contract_id"),
                row.getString("milestone_id"), row.getString("buyer_id"), row.getString("seller_id"), row.getString("org"), row.getString("status"),
                row.getTimestamp("requested_at").toInstant(), row.getTimestamp("report_due_at").toInstant(), row.getString("intake_case_id"),
                confirmed == null ? null : confirmed.toInstant());
    }
}
