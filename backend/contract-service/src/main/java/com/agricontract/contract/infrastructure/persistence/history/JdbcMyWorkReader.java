package com.agricontract.contract.infrastructure.persistence.history;

import com.agricontract.contract.application.dto.MyWorkViews;
import com.agricontract.contract.application.dto.MyWorkViews.DisputeKind;
import com.agricontract.contract.application.dto.MyWorkViews.FileRow;
import com.agricontract.contract.application.dto.MyWorkViews.StoredDispute;
import com.agricontract.contract.application.dto.MyWorkViews.StoredMilestone;
import com.agricontract.contract.application.port.MyWorkReader;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.BreachRequester;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.EvidenceScanStatus;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** The lists across a party's contracts (#1051), read from the records themselves: no inbox table to keep in step. */
@Repository
@RequiredArgsConstructor
public class JdbcMyWorkReader implements MyWorkReader {
    private static final String MINE = "(c.buyer_id = ? OR c.seller_id = ?)";
    private static final String OTHER_ORG =
            "CASE WHEN c.buyer_id = ? THEN c.seller_org_name ELSE c.buyer_org_name END";

    /** A buyer's flag that never became a case; once the seller contests, the case row stands for both. */
    private static final String FLAGS = "SELECT 'FLAG' AS kind, NULL AS case_id, c.contract_id, m.milestone_id,"
            + " c.product_name, " + OTHER_ORG + " AS other_org, c.buyer_id, m.flag_issue_type AS reason,"
            + " m.flagged_at AS opened_at, (c.status = 'ACTIVE' AND m.status = 'AWAITING_SELLER_RESPONSE') AS is_open,"
            + " 'SELLER' AS alleged_role, NULL AS final_role, NULL AS requested_by, NULL AS case_status,"
            + " NULL AS contest_status, NULL AS contest_deadline, 0 AS computed, 0 AS held, 0 AS second_report,"
            + " m.batch_amount FROM milestone m JOIN contracts c ON c.contract_id = m.contract_id WHERE " + MINE
            + " AND m.flagged_at IS NOT NULL AND m.breach_case_id IS NULL";

    private static final String SECOND_REPORT = "(b.contest_status = 'CONTESTED' AND EXISTS (SELECT 1 FROM"
            + " remedy_decision d WHERE d.breach_case_id = b.breach_case_id AND d.status = 'PENDING_CONTEST'))";

    private static final String CASES = "SELECT IF(b.breach_reason_code = 'FORCE_MAJEURE', 'FORCE_MAJEURE',"
            + " 'BREACH_CASE') AS kind, b.breach_case_id AS case_id, c.contract_id, b.milestone_id, c.product_name, "
            + OTHER_ORG + " AS other_org, c.buyer_id, b.breach_reason_code AS reason, b.reported_at AS opened_at,"
            + " (b.status <> 'RESOLVED' OR b.contest_status = 'OPEN' OR " + SECOND_REPORT + ") AS is_open,"
            + " b.alleged_breaching_role AS alleged_role, b.final_breaching_role AS final_role, b.requested_by,"
            + " b.status AS case_status, b.contest_status, b.contest_deadline,"
            + " (b.computed_resolution IS NOT NULL) AS computed, EXISTS (SELECT 1 FROM force_majeure_claim f"
            + " WHERE f.held_breach_case_id = b.breach_case_id AND f.applied_at IS NULL) AS held, " + SECOND_REPORT
            + " AS second_report, m.batch_amount FROM breach_case b JOIN contracts c ON c.contract_id = b.contract_id"
            + " LEFT JOIN milestone m ON m.milestone_id = b.milestone_id WHERE " + MINE;

    private static final String DISPUTES = "(" + FLAGS + " UNION ALL " + CASES + ") x";

    private final JdbcTemplate jdbc;

    @Override
    public List<StoredMilestone> milestones(String userId, SignerRole role, LocalDate from, LocalDate to) {
        List<Object> args = new ArrayList<>(List.of(userId));
        String party = MINE;
        args.add(userId);
        if (role == null) {
            args.add(userId);
        } else {
            party = role == SignerRole.BUYER ? "c.buyer_id = ?" : "c.seller_id = ?";
        }
        args.addAll(List.of(from, to, to));
        return jdbc.query("SELECT m.*, c.product_name, c.agreed_price, " + OTHER_ORG + " AS other_org FROM milestone m"
                        + " JOIN contracts c ON c.contract_id = m.contract_id WHERE " + party
                        + " AND (c.status IN ('ACTIVE', 'SETTLED') OR m.status = 'SETTLED')"
                        + " AND (m.funding_scheduled_date BETWEEN ? AND ? OR m.expected_delivery_date <= ?)",
                (rs, n) -> new StoredMilestone(rs.getString("contract_id"), rs.getString("milestone_id"),
                        rs.getInt("milestone_index"), rs.getString("product_name"), rs.getString("other_org"),
                        MilestoneStatus.valueOf(rs.getString("status")),
                        rs.getObject("funding_scheduled_date", LocalDate.class),
                        rs.getObject("expected_delivery_date", LocalDate.class),
                        rs.getInt("funding_delay_business_days") + rs.getInt("grace_days")
                                + rs.getInt("force_majeure_delay_business_days"),
                        new BigDecimal(rs.getBigDecimal("committed_quantity").stripTrailingZeros().toPlainString()), rs.getBigDecimal("batch_amount"),
                        rs.getBigDecimal("effective_unit_price") == null ? rs.getBigDecimal("agreed_price")
                                : rs.getBigDecimal("effective_unit_price")), args.toArray());
    }

    @Override
    public MyWorkViews.Page<StoredDispute> disputes(String userId, Boolean open, int page, int size) {
        String where = open == null ? "" : open ? " WHERE x.is_open = 1" : " WHERE x.is_open = 0";
        List<Object> args = new ArrayList<>(disputeArgs(userId));
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + DISPUTES + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<StoredDispute> rows = jdbc.query("SELECT p.*, r.requested_at AS inspection_asked_at,"
                + " (SELECT a.report_due_at FROM level1_5_assignment a WHERE a.milestone_id = p.milestone_id"
                + " AND a.assigned_at >= r.requested_at ORDER BY a.assigned_at DESC LIMIT 1) AS report_due_at"
                + " FROM (SELECT x.* FROM " + DISPUTES + where
                + " ORDER BY x.is_open DESC, x.opened_at DESC, x.contract_id, x.milestone_id, x.case_id"
                + " LIMIT ? OFFSET ?) p LEFT JOIN (SELECT milestone_id, MAX(requested_at) AS requested_at"
                + " FROM level1_5_request WHERE ended_at IS NULL GROUP BY milestone_id) r"
                + " ON r.milestone_id = p.milestone_id"
                + " ORDER BY p.is_open DESC, p.opened_at DESC, p.contract_id, p.milestone_id, p.case_id",
                (rs, n) -> new StoredDispute(DisputeKind.valueOf(rs.getString("kind")), rs.getString("case_id"),
                        rs.getString("contract_id"), rs.getString("milestone_id"), rs.getString("product_name"),
                        rs.getString("other_org"),
                        userId.equals(rs.getString("buyer_id")) ? SignerRole.BUYER : SignerRole.SELLER,
                        rs.getString("reason"), instant(rs, "opened_at"), rs.getBoolean("is_open"),
                        read(rs, "alleged_role", SignerRole::valueOf), read(rs, "final_role", SignerRole::valueOf),
                        read(rs, "requested_by", BreachRequester::valueOf),
                        read(rs, "case_status", BreachCaseStatus::valueOf),
                        read(rs, "contest_status", ContestStatus::valueOf), instant(rs, "contest_deadline"),
                        rs.getBoolean("computed"), rs.getBoolean("held"), rs.getBoolean("second_report"),
                        rs.getTimestamp("inspection_asked_at") != null, instant(rs, "report_due_at"),
                        rs.getBigDecimal("batch_amount")), args.toArray());
        return new MyWorkViews.Page<>(rows, total == null ? 0 : total);
    }

    @Override
    public long contractsInDispute(String userId) {
        Long n = jdbc.queryForObject("SELECT COUNT(DISTINCT x.contract_id) FROM " + DISPUTES
                + " WHERE x.is_open = 1", Long.class, disputeArgs(userId).toArray());
        return n == null ? 0 : n;
    }

    /** OTHER_ORG and MINE of both halves of the union. */
    private static List<Object> disputeArgs(String userId) {
        return List.of(userId, userId, userId, userId, userId, userId);
    }

    @Override
    public MyWorkViews.Page<FileRow> files(String userId, String text, int page, int size) {
        StringBuilder from = new StringBuilder(" FROM milestone_evidence_file e JOIN contracts c"
                + " ON c.contract_id = e.contract_id LEFT JOIN file_scan_outcome o ON o.file_id = e.file_id WHERE "
                + MINE + " AND e.content_type IS NOT NULL AND e.size_bytes IS NOT NULL");
        List<Object> args = new ArrayList<>(List.of(userId, userId));
        if (text != null && !text.isBlank()) {
            // '!' escapes the caller's own wildcards; the name is the one MilestoneEvidenceFile#fileName builds
            String like = "%" + text.trim().replaceAll("[!%_]", "!$0") + "%";
            // file_id is ascii_bin, so the name would compare case-sensitively; every name is lower case
            String name = like.toLowerCase(Locale.ROOT);
            from.append(" AND (c.product_name LIKE ? ESCAPE '!' OR ").append(OTHER_ORG)
                    .append(" LIKE ? ESCAPE '!' OR CONCAT('milestone-evidence-', e.file_id, CASE e.content_type"
                            + " WHEN 'image/jpeg' THEN '.jpg' WHEN 'image/png' THEN '.png' WHEN 'application/pdf'"
                            + " THEN '.pdf' ELSE '.bin' END) LIKE ? ESCAPE '!')");
            args.addAll(List.of(like, userId, like, name));
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*)" + from, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<FileRow> rows = jdbc.query("SELECT e.*, o.status AS scan_status, c.product_name" + from
                + " ORDER BY e.uploaded_at DESC, e.file_id LIMIT ? OFFSET ?", (rs, n) -> new FileRow(
                new MilestoneEvidenceFile(rs.getString("file_id"), rs.getString("milestone_id"),
                        rs.getString("contract_id"), rs.getString("uploaded_by"),
                        SignerRole.valueOf(rs.getString("uploader_role")), instant(rs, "uploaded_at"),
                        rs.getString("scan_status") == null ? EvidenceScanStatus.PROCESSING
                                : EvidenceScanStatus.valueOf(rs.getString("scan_status")),
                        rs.getString("content_type"), rs.getObject("size_bytes", Long.class)),
                rs.getString("product_name")), args.toArray());
        return new MyWorkViews.Page<>(rows, total == null ? 0 : total);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp at = rs.getTimestamp(column);
        return at == null ? null : at.toInstant();
    }

    private static <T> T read(ResultSet rs, String column, Function<String, T> parse) throws SQLException {
        String value = rs.getString(column);
        return value == null ? null : parse.apply(value);
    }
}
