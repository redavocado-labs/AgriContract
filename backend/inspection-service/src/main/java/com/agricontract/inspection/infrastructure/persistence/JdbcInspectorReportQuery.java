package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.InspectorReportQuery;
import com.agricontract.inspection.application.readmodel.MyInspectionReport;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcInspectorReportQuery implements InspectorReportQuery {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcInspectorReportQuery(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<AssignmentReport> find(String commissionId, String inspectorId) {
        return jdbc.query("""
                SELECT a.inspector_id, r.report_id, r.report_file_id, r.confirmed_at, r.normalized_result
                FROM level1_5_inspection_assignment a
                LEFT JOIN inspection_report r ON r.l15_commission_id = a.commission_id
                  AND r.contract_id = a.contract_id AND r.milestone_id = a.milestone_id
                  AND r.inspector_id = a.inspector_id AND r.tier = 'LEVEL_1_5' AND r.status = 'CONFIRMED'
                  AND a.inspector_id = ?
                WHERE a.commission_id = ?
                """, (rs, row) -> {
            MyInspectionReport report = null;
            if (rs.getString("report_id") != null) {
                if (rs.getString("report_file_id") == null)
                    throw new IllegalStateException("Persisted inspection report has no file binding");
                try {
                    Map<String, Object> result = json.readerFor(new TypeReference<Map<String, Object>>() {})
                            .with(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                            .readValue(rs.getString("normalized_result"));
                    if (result == null) throw new IllegalStateException("Persisted inspection result is null");
                    report = new MyInspectionReport(commissionId, rs.getString("report_file_id"),
                            rs.getTimestamp("confirmed_at").toInstant(), result);
                } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
                    throw new IllegalStateException("Invalid persisted inspection result", failure);
                }
            }
            return new AssignmentReport(rs.getString("inspector_id"), report);
        }, inspectorId, commissionId).stream().findFirst();
    }
}
