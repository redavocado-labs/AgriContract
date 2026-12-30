package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.dto.Pending;
import com.agricontract.inspection.application.dto.Notice;
import com.agricontract.inspection.application.dto.Commission;
import com.agricontract.inspection.application.dto.Email;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.Level2IntakeStore;
import com.agricontract.inspection.infrastructure.hashing.JcsCanonicalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Uses inspection_report, never a second report table or a parallel report hash implementation. */
@Repository
public class JdbcLevel2IntakeStore implements Level2IntakeStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final JcsCanonicalizer canonicalizer;
    private final OutboxWriter outbox;
    public JdbcLevel2IntakeStore(JdbcTemplate jdbc, ObjectMapper json, JcsCanonicalizer canonicalizer, OutboxWriter outbox) {
        this.jdbc = jdbc; this.json = json; this.canonicalizer = canonicalizer; this.outbox = outbox;
    }
    @Override public boolean fileClaimed(String fileId) {
        return !jdbc.queryForList("SELECT file_id FROM level2_file_receipt WHERE file_id=?", String.class, fileId).isEmpty();
    }
    @Override public boolean claimFile(String fileId, String eventId) {
        return jdbc.update("INSERT IGNORE INTO level2_file_receipt(file_id,event_id) VALUES (?,?)", fileId, eventId) == 1;
    }
    @Override public void insertPending(String reportId, String fileId, String hash, Email email, String source, Commission match) {
        jdbc.update("""
                INSERT INTO inspection_report
                (report_id,tier,status,content,report_file_id,report_file_hash,ingestion_source,received_via,
                 spf_dkim_result,received_at,commission_id,contract_id,milestone_id,external_org)
                VALUES (?,'LEVEL_2','PENDING_REVIEW',?,?,?,'AUTO_EMAIL','EMAIL',?,?,?,?,?,?)
                """, reportId, source, fileId, hash, email.spfDkimResult(), Timestamp.from(Instant.parse(email.receivedAt())),
                match == null ? null : match.commissionId(), match == null ? null : match.contractId(),
                match == null ? null : match.milestoneId(), match == null ? null : match.org());
        if (match != null) {
            jdbc.update("UPDATE level2_inspection_commission SET status='REPORT_UNDER_REVIEW' WHERE commission_id=? AND status IN ('CASE_ID_CONFIRMED','REPORT_UNDER_REVIEW')",
                    match.commissionId());
        }
    }
    @Override public void insertNotice(String eventId, Email email, String snippet, String source) {
        jdbc.update("INSERT IGNORE INTO level2_email_notice(event_id,source_json,received_at) VALUES (?,?,?)",
                eventId, source, Timestamp.from(Instant.parse(email.receivedAt())));
    }
    @Override public List<Commission> matchingCandidates(String status) {
        return jdbc.query("SELECT * FROM level2_inspection_commission WHERE status=? ORDER BY commission_id", this::commission, status);
    }
    @Override public List<Notice> notices(boolean handled) {
        return jdbc.query("SELECT * FROM level2_email_notice WHERE (handled_at IS NOT NULL)=? ORDER BY received_at DESC,event_id DESC", this::notice, handled);
    }
    @Override public List<Pending> pending() {
        return jdbc.query("SELECT * FROM inspection_report WHERE tier='LEVEL_2' AND status='PENDING_REVIEW' ORDER BY received_at,report_id", (r, i) -> {
            JsonNode meta = read(r.getString("content")).path("emailMeta");
            return new Pending(r.getString("report_id"), r.getString("report_file_id"), r.getString("report_file_hash"),
                    meta.path("receivedAt").asText(), meta.path("senderDomain").asText(), r.getString("spf_dkim_result"),
                    meta.path("subject").asText(), r.getString("commission_id"), r.getString("contract_id"), r.getString("milestone_id"));
        });
    }
    @Override public Optional<Commission> lockCommission(String id) {
        return jdbc.query("SELECT * FROM level2_inspection_commission WHERE commission_id=? FOR UPDATE", this::commission, id).stream().findFirst();
    }
    @Override public Optional<Commission> findCommission(String id) {
        return jdbc.query("SELECT * FROM level2_inspection_commission WHERE commission_id=?", this::commission, id).stream().findFirst();
    }
    @Override public Optional<Report> findReport(String id) {
        return jdbc.query("SELECT * FROM inspection_report WHERE report_id=? AND tier='LEVEL_2'", (r, i) -> new Report(
                r.getString("report_id"), r.getString("report_file_id"), r.getString("report_file_hash"), r.getString("status"), r.getString("commission_id")), id).stream().findFirst();
    }
    @Override public Optional<Report> lockReport(String id) {
        return jdbc.query("SELECT * FROM inspection_report WHERE report_id=? AND tier='LEVEL_2' FOR UPDATE", (r, i) -> new Report(
                r.getString("report_id"), r.getString("report_file_id"), r.getString("report_file_hash"), r.getString("status"), r.getString("commission_id")), id).stream().findFirst();
    }
    @Override public Optional<Notice> lockNotice(String id) {
        return jdbc.query("SELECT * FROM level2_email_notice WHERE event_id=? FOR UPDATE", this::notice, id).stream().findFirst();
    }
    @Override public boolean wasOpened(String id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT opened_at IS NOT NULL FROM inspection_report WHERE report_id=? AND tier='LEVEL_2'", Boolean.class, id));
    }
    @Override public boolean hasConfirmedReport(Commission c) {
        return !jdbc.queryForList("SELECT report_id FROM inspection_report WHERE contract_id=? AND milestone_id=? AND tier='LEVEL_2' AND status='CONFIRMED' FOR UPDATE",
                c.contractId(), c.milestoneId()).isEmpty();
    }
    @Override public boolean caseIdInUse(Commission c, String caseId) {
        return !jdbc.queryForList("SELECT commission_id FROM level2_inspection_commission WHERE org=? AND intake_case_id=? AND commission_id<>? FOR UPDATE",
                c.org(), caseId, c.commissionId()).isEmpty();
    }
    @Override public void confirmCase(Commission c, String caseId, String actor, Instant at) {
        try {
            jdbc.update("UPDATE level2_inspection_commission SET intake_case_id=?,status='CASE_ID_CONFIRMED',case_id_confirmed_at=?,case_id_confirmed_by_operator_id=? WHERE commission_id=?",
                    caseId, Timestamp.from(at), actor, c.commissionId());
        } catch (org.springframework.dao.DuplicateKeyException conflict) { throw new Level2IntakeException(409, "COMMISSION_STATE_CONFLICT"); }
    }
    @Override public void handleNotice(String id, String commission, String actor, Instant at) {
        jdbc.update("UPDATE level2_email_notice SET handled_commission_id=?,handled_by_operator_id=?,handled_at=? WHERE event_id=?",
                commission, actor, Timestamp.from(at), id);
    }
    @Override public void reject(Report report, Commission c, String actor, String verification, Instant at) {
        int updated = jdbc.update("""
                UPDATE inspection_report SET status='REJECTED',commission_id=?,contract_id=?,milestone_id=?,external_org=?,
                    reviewed_by_operator_id=?,reviewed_at=?,external_verification_status=?,external_verification_checked_at=?
                WHERE report_id=? AND tier='LEVEL_2' AND status='PENDING_REVIEW'
                """, c.commissionId(), c.contractId(), c.milestoneId(), c.org(), actor, Timestamp.from(at), verification,
                verification == null ? null : Timestamp.from(at), report.reportId());
        if (updated != 1) throw new Level2IntakeException(409, "REPORT_STATE_CONFLICT");
        boolean anotherPending = !jdbc.queryForList("SELECT report_id FROM inspection_report WHERE tier='LEVEL_2' AND commission_id=? AND status='PENDING_REVIEW'", String.class, c.commissionId()).isEmpty();
        if (!anotherPending) {
            jdbc.update("UPDATE level2_inspection_commission SET status=?,confirmed_at=NULL WHERE commission_id=? AND status='REPORT_UNDER_REVIEW'",
                    c.caseId() == null ? "REQUESTED" : "CASE_ID_CONFIRMED", c.commissionId());
        }
    }
    @Override public void associateForReview(Report report, Commission c) {
        if (report.commissionId() == null) {
            jdbc.update("UPDATE inspection_report SET commission_id=?,contract_id=?,milestone_id=?,external_org=? WHERE report_id=? AND status='PENDING_REVIEW'",
                    c.commissionId(), c.contractId(), c.milestoneId(), c.org(), report.reportId());
        }
        jdbc.update("UPDATE level2_inspection_commission SET status='REPORT_UNDER_REVIEW' WHERE commission_id=? AND status IN ('REQUESTED','CASE_ID_CONFIRMED')",
                c.commissionId());
    }
    @Override public void bindManual(ManualFile f, Instant at) {
        jdbc.update("""
                INSERT INTO level2_manual_report_file(file_id,commission_id,uploaded_by_operator_id,report_file_hash,upload_status,uploaded_at)
                VALUES (?,?,?,?,?,?)
                """, f.fileId(), f.commissionId(), f.uploadedBy(), f.reportFileHash(), f.status(), Timestamp.from(at));
    }
    @Override public Optional<ManualFile> existingManualUpload(String actor, String key, String commissionId) {
        var rows = jdbc.query("SELECT response_json FROM level2_intake_idempotency WHERE actor_id=? AND idempotency_key=?",
                (r, i) -> r.getString("response_json"), actor, key);
        if (rows.isEmpty() || rows.getFirst() == null) return Optional.empty();
        JsonNode value = read(rows.getFirst());
        String fileId = value.path("fileId").asText(null);
        String status = value.path("status").asText(null);
        if (fileId == null || status == null) return Optional.empty();
        return jdbc.query("SELECT * FROM level2_manual_report_file WHERE file_id=? AND commission_id=?", (r, i) -> new ManualFile(
                r.getString("file_id"), r.getString("commission_id"), r.getString("uploaded_by_operator_id"),
                r.getString("report_file_hash"), r.getString("upload_status")), fileId, commissionId).stream().findFirst();
    }
    @Override public void insertManual(Report report, Commission c, ManualFile file, Instant at) {
        try {
            String source = json.writeValueAsString(Map.of("fileId", file.fileId(), "uploadedByOperatorId", file.uploadedBy()));
            jdbc.update("""
                    INSERT INTO inspection_report
                    (report_id,tier,status,content,report_file_id,report_file_hash,ingestion_source,received_via,
                     received_at,commission_id,contract_id,milestone_id,external_org)
                    VALUES (?,'LEVEL_2','PENDING_REVIEW',?,?,?,'OPERATOR_MANUAL','OPERATOR_MANUAL',?,?,?,?,?)
                    """, report.reportId(), source, file.fileId(), file.reportFileHash(), Timestamp.from(at),
                    c.commissionId(), c.contractId(), c.milestoneId(), c.org());
        } catch (org.springframework.dao.DuplicateKeyException duplicate) { throw new Level2IntakeException(409, "REPORT_STATE_CONFLICT"); }
        catch (com.fasterxml.jackson.core.JsonProcessingException impossible) { throw new IllegalStateException(impossible); }
    }
    @Override @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void confirm(Confirmation confirmation) {
        var r = confirmation.report(); var c = confirmation.commission();
        var at = Timestamp.from(confirmation.confirmedAt());
        String normalized = new String(canonicalizer.canonicalize(confirmation.result()), java.nio.charset.StandardCharsets.UTF_8);
        int changed = jdbc.update("""
                UPDATE inspection_report SET status='CONFIRMED',commission_id=?,contract_id=?,milestone_id=?,external_org=?,
                    normalized_result=?,result_hash=?,report_hash=?,confirmed_at=?,confirmed_by_operator_id=?,
                    reviewed_by_operator_id=?,reviewed_at=?,external_verification_status=?,external_verification_checked_at=?
                WHERE report_id=? AND tier='LEVEL_2' AND status='PENDING_REVIEW' AND report_file_hash=?
                """, c.commissionId(), c.contractId(), c.milestoneId(), c.org(), normalized, confirmation.resultHash(),
                confirmation.reportHash(), at, confirmation.operatorId(), confirmation.operatorId(), at,
                confirmation.verification(), confirmation.verification() == null ? null : at, r.reportId(), r.reportFileHash());
        if (changed != 1) throw new Level2IntakeException(409, "REPORT_STATE_CONFLICT");
        if (jdbc.update("UPDATE level2_inspection_commission SET status='CONFIRMED',confirmed_at=? WHERE commission_id=? AND status IN ('REQUESTED','CASE_ID_CONFIRMED','REPORT_UNDER_REVIEW')",
                at, c.commissionId()) != 1) throw new Level2IntakeException(409, "COMMISSION_STATE_CONFLICT");
        try {
            String timestamp = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'")
                    .withZone(java.time.ZoneOffset.UTC).format(confirmation.confirmedAt());
            var payload = Map.<String,Object>of("reportId", r.reportId(), "contractId", c.contractId(), "milestoneId", c.milestoneId(),
                    "tier", "LEVEL_2", "normalizedResult", json.readTree(normalized), "resultHash", confirmation.resultHash(),
                    "reportFileHash", r.reportFileHash(), "reportHash", confirmation.reportHash(), "confirmedAt", timestamp,
                    "confirmedByOperatorId", confirmation.operatorId());
            var eventId = UUID.randomUUID();
            outbox.append(new EventEnvelope(eventId, "inspection.report_confirmed", 1, confirmation.confirmedAt(), "inspection-service",
                    r.reportId(), eventId.toString(), null, null, payload));
        } catch (com.fasterxml.jackson.core.JsonProcessingException impossible) { throw new IllegalStateException(impossible); }
    }
    @Override public Optional<ManualFile> manualFile(String id, String commission) {
        return jdbc.query("SELECT * FROM level2_manual_report_file WHERE file_id=? AND commission_id=? FOR UPDATE", (r, i) -> new ManualFile(
                r.getString("file_id"), r.getString("commission_id"), r.getString("uploaded_by_operator_id"), r.getString("report_file_hash"), r.getString("upload_status")), id, commission).stream().findFirst();
    }
    @Override public <T> T once(String actor, String key, String operation, Object request, Class<T> type, Supplier<T> action) {
        try {
            byte[] canonical = canonicalizer.canonicalizeJson(json.writeValueAsString(Map.of("operation", operation, "request", request)));
            String hash = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(canonical));
            jdbc.update("INSERT IGNORE INTO level2_intake_idempotency(actor_id,idempotency_key,request_hash) VALUES (?,?,?)", actor, key, hash);
            var saved = jdbc.queryForMap("SELECT request_hash,response_json FROM level2_intake_idempotency WHERE actor_id=? AND idempotency_key=? FOR UPDATE", actor, key);
            if (!hash.equals(saved.get("request_hash"))) throw new Level2IntakeException(409, "IDEMPOTENCY_KEY_REUSED");
            if (saved.get("response_json") != null) return json.readValue(saved.get("response_json").toString(), type);
            T result = action.get();
            jdbc.update("UPDATE level2_intake_idempotency SET response_json=? WHERE actor_id=? AND idempotency_key=?", json.writeValueAsString(result), actor, key);
            return result;
        } catch (com.fasterxml.jackson.core.JsonProcessingException | java.security.NoSuchAlgorithmException invalid) {
            throw new IllegalStateException("Cannot encode intake idempotency record", invalid);
        }
    }
    private Commission commission(ResultSet r, int i) throws SQLException {
        return new Commission(r.getString("commission_id"), r.getString("contract_id"), r.getString("milestone_id"),
                r.getString("org"), r.getString("status"), r.getTimestamp("requested_at").toInstant().toString(),
                r.getTimestamp("report_due_at").toInstant().toString(), r.getString("intake_case_id"), r.getString("request_email"));
    }
    private Notice notice(ResultSet r, int i) throws SQLException {
        var p = read(r.getString("source_json"));
        return new Notice(r.getString("event_id"), p.path("senderDomain").asText(), p.path("spfDkimResult").asText(),
                p.path("subject").asText(), p.path("snippet").asText(), p.path("receivedAt").asText(), null, null, r.getTimestamp("handled_at") != null);
    }
    private JsonNode read(String value) {
        try { return json.readTree(value); }
        catch (com.fasterxml.jackson.core.JsonProcessingException invalid) { throw new IllegalStateException("Invalid stored evidence", invalid); }
    }
}
