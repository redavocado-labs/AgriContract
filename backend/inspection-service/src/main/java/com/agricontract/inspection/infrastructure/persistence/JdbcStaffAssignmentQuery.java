package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.StaffAssignmentQuery;
import com.agricontract.inspection.application.readmodel.InspectorAssignment.Status;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcStaffAssignmentQuery implements StaffAssignmentQuery {
    private static final String ROWS = """
            SELECT a.commission_id, a.contract_id, a.milestone_id, a.inspector_id, a.assigned_at, a.report_due_at,
              CASE WHEN r.report_id IS NOT NULL THEN 'SUBMITTED'
                   WHEN a.ended_at IS NULL THEN 'PENDING'
                   WHEN a.ended_at < a.report_due_at THEN 'CANCELLED' ELSE 'EXPIRED' END AS assignment_status
            FROM level1_5_inspection_assignment a
            LEFT JOIN inspection_report r ON r.l15_commission_id = a.commission_id
              AND r.tier = 'LEVEL_1_5' AND r.status = 'CONFIRMED'
            """;
    private final JdbcTemplate jdbc;
    public JdbcStaffAssignmentQuery(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public Page list(String status, int page, int size, Instant now) {
        String filtered = " FROM (" + ROWS + ") assignments WHERE (? IS NULL OR assignment_status = ?)";
        long total = jdbc.queryForObject("SELECT COUNT(*)" + filtered, Long.class, status, status);
        var content = jdbc.query("SELECT *" + filtered + """
                 ORDER BY CASE WHEN assignment_status = 'PENDING' AND report_due_at <= ? THEN 0 ELSE 1 END,
                          report_due_at, commission_id
                 LIMIT ? OFFSET ?
                """, (rs, row) -> new Assignment(rs.getString("commission_id"), rs.getString("contract_id"),
                rs.getString("milestone_id"), rs.getString("inspector_id"), rs.getTimestamp("assigned_at").toInstant(),
                rs.getTimestamp("report_due_at").toInstant(), Status.valueOf(rs.getString("assignment_status"))),
                status, status, Timestamp.from(now), size, page * size);
        return new Page(content, total);
    }
}
