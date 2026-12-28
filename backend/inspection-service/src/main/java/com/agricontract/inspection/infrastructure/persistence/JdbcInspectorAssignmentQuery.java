package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.dto.InspectionGoods;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Clock;

import com.agricontract.inspection.application.port.InspectorAssignmentQuery;
import com.agricontract.inspection.application.readmodel.InspectorAssignment;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcInspectorAssignmentQuery implements InspectorAssignmentQuery {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ObjectMapper json;

    public JdbcInspectorAssignmentQuery(JdbcTemplate jdbc, Clock clock, ObjectMapper json) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.json = json;
    }

    @Override
    public List<InspectorAssignment> findForInspector(String inspectorId) {
        var now = clock.instant();
        return jdbc.query("""
                SELECT a.commission_id, a.contract_id, a.milestone_id,
                       a.assigned_at, a.report_due_at, a.ended_at, a.free_cancel_until, a.goods,
                       CASE
                         WHEN r.report_id IS NOT NULL THEN 'SUBMITTED'
                         WHEN a.ended_at IS NULL THEN 'PENDING'
                         WHEN a.ended_at < a.report_due_at THEN 'CANCELLED'
                         ELSE 'EXPIRED'
                       END AS assignment_status
                FROM level1_5_inspection_assignment a
                LEFT JOIN inspection_report r
                  ON r.l15_commission_id = a.commission_id
                 AND r.tier = 'LEVEL_1_5' AND r.status = 'CONFIRMED'
                WHERE a.inspector_id = ?
                ORDER BY a.assigned_at DESC, a.commission_id DESC
                """, (rs, rowNum) -> new InspectorAssignment(
                rs.getString("commission_id"), rs.getString("contract_id"), rs.getString("milestone_id"),
                rs.getTimestamp("assigned_at").toInstant(), rs.getTimestamp("report_due_at").toInstant(),
                rs.getTimestamp("ended_at") == null ? null : rs.getTimestamp("ended_at").toInstant(),
                InspectorAssignment.Status.valueOf(rs.getString("assignment_status")),
                com.agricontract.inspection.domain.service.AssignmentDeclinePolicy.allowed(
                        rs.getTimestamp("ended_at") == null ? null : rs.getTimestamp("ended_at").toInstant(),
                        rs.getTimestamp("free_cancel_until").toInstant(), now),
                goods(rs.getString("goods"))), inspectorId);
    }
    private InspectionGoods goods(String value) {
        if (value == null) return null;
        try { return json.readValue(value, InspectionGoods.class); }
        catch (JsonProcessingException invalid) {
            throw new IllegalStateException("Invalid stored goods snapshot", invalid);
        }
    }
}
