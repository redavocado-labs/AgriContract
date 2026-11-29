package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commission;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commissions;
import java.sql.Timestamp;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcLevel2Commissions implements Commissions {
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
}
