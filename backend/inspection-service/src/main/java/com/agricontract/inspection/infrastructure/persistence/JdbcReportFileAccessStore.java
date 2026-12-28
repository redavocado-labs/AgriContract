package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.ReportFileAccessStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcReportFileAccessStore implements ReportFileAccessStore {
    private final JdbcTemplate jdbc;
    public JdbcReportFileAccessStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String REPORTS = """
            SELECT r.report_id,r.report_file_id,r.tier,r.status,a.inspector_id,
              CASE WHEN r.tier='LEVEL_1_5' THEN a.buyer_organization_id ELSE s.buyer_organization_id END AS buyer_org,
              CASE WHEN r.tier='LEVEL_1_5' THEN a.seller_organization_id ELSE s.seller_organization_id END AS seller_org
            FROM inspection_report r
            LEFT JOIN level1_5_inspection_assignment a ON r.tier='LEVEL_1_5' AND a.commission_id=r.l15_commission_id
              AND a.contract_id=r.contract_id AND a.milestone_id=r.milestone_id AND a.inspector_id=r.inspector_id
            LEFT JOIN level2_inspection_commission c ON r.tier='LEVEL_2' AND c.commission_id=r.commission_id
              AND c.contract_id=r.contract_id AND c.milestone_id=r.milestone_id
            LEFT JOIN inspection_request_snapshot s ON s.contract_id=r.contract_id AND s.milestone_id=r.milestone_id
            WHERE r.report_file_id IS NOT NULL AND (
              (r.tier='LEVEL_1_5' AND a.commission_id IS NOT NULL) OR
              (r.tier='LEVEL_2' AND (c.commission_id IS NOT NULL OR
                (r.commission_id IS NULL AND r.contract_id IS NULL AND r.milestone_id IS NULL))))
            """;
    private static final RowMapper<BoundReport> ROW = (r, n) -> new BoundReport(r.getString("report_id"),
            r.getString("report_file_id"), r.getString("tier"), r.getString("status"), r.getString("inspector_id"),
            r.getString("buyer_org"), r.getString("seller_org"));

    @Override public Optional<BoundReport> find(String contract, String milestone, String file) {
        return jdbc.query(REPORTS + " AND r.contract_id=? AND r.milestone_id=? AND r.report_file_id=?", ROW,
                contract, milestone, file).stream().findFirst();
    }
    @Override public Optional<BoundReport> findLevel2(String report) {
        return jdbc.query(REPORTS + " AND r.report_id=? AND r.tier='LEVEL_2'", ROW, report).stream().findFirst();
    }
    @Override @Transactional(propagation = Propagation.MANDATORY)
    public void recordRead(BoundReport report, String contract, String milestone, String actor, String role, Instant at) {
        // Lock only the report: review takes milestone/commission locks before this same row.
        var current = jdbc.queryForList("""
                SELECT report_id FROM inspection_report WHERE report_id=? AND report_file_id=? AND tier=?
                  AND (? IS NULL OR contract_id=?) AND (? IS NULL OR milestone_id=?) FOR UPDATE
                """, String.class, report.reportId(), report.fileId(), report.tier(), contract, contract, milestone, milestone);
        if (current.isEmpty()) throw new Level2IntakeException(404, "REPORT_FILE_NOT_FOUND");
        if (role.equals("OPERATOR") && report.tier().equals("LEVEL_2")) {
            jdbc.update("""
                    UPDATE inspection_report SET opened_by_operator_id=?,opened_at=?
                    WHERE report_id=? AND opened_at IS NULL
                    """, actor, Timestamp.from(at), report.reportId());
        }
        jdbc.update("""
                INSERT INTO inspection_report_file_read_audit(read_id,report_id,file_id,actor_id,actor_role,read_at)
                VALUES (?,?,?,?,?,?)
                """, UUID.randomUUID().toString(), report.reportId(), report.fileId(), actor, role, Timestamp.from(at));
    }
}
