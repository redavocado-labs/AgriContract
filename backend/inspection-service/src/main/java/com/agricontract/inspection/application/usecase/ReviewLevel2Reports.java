package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.dto.StoredFile;
import com.agricontract.inspection.application.dto.Pending;
import com.agricontract.inspection.application.dto.Notice;
import com.agricontract.inspection.application.dto.Commission;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.port.Level2IntakeStore.*;
import com.agricontract.inspection.domain.model.InspectionSettlementResultV1;
import com.agricontract.inspection.domain.model.ReportCommitment;
import com.agricontract.inspection.domain.model.InspectionTier;
import com.agricontract.inspection.domain.service.InspectionCanonicalizer;
import com.agricontract.inspection.domain.service.InspectionHashes;
import com.agricontract.inspection.domain.repository.AssignmentLifecycleRepository;
import java.io.InputStream;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Authenticated actor is obtained here, including calls that bypass the HTTP adapter. */
public final class ReviewLevel2Reports {
    public record Review(String decision, String commissionId, InspectionSettlementResultV1 normalizedResult, String externalVerificationStatus) {}
    public record Manual(String fileId, InspectionSettlementResultV1 normalizedResult, String externalVerificationStatus) {}
    public record CaseId(String caseId, String emailNoticeId) {}
    public interface ManualFiles {
        ManualFile upload(String commission, String actor, String key, String type, long length, InputStream body);
        void verifyReady(ManualFile file);
    }
    private final Level2IntakeStore store;
    private final TransactionRunner transactions;
    private final Level2ReviewContracts.Operator operator;
    private final AssignmentLifecycleRepository milestones;
    private final InspectionHashes hashes;
    private final ManualFiles files;
    private final Clock clock;
    public ReviewLevel2Reports(Level2IntakeStore store, TransactionRunner transactions, Level2ReviewContracts.Operator operator,
            AssignmentLifecycleRepository milestones, InspectionCanonicalizer canonicalizer, ManualFiles files, Clock clock) {
        this.store = store; this.transactions = transactions; this.operator = operator;
        this.milestones = milestones; this.hashes = new InspectionHashes(canonicalizer); this.files = files; this.clock = clock;
    }
    public List<Notice> notices(boolean handled) {
        operator.requireOperator();
        return transactions.inReadOnlyTransaction(() -> {
            var candidates = store.matchingCandidates("REQUESTED");
            return store.notices(handled).stream().map(n -> {
                String text = n.subject() + "\n" + n.snippet();
                var suggestion = n.handled() ? Optional.<Commission>empty() : Level2EmailMatching.suggest(candidates, n.senderDomain(), text);
                return new Notice(n.emailNoticeId(), n.senderDomain(), n.spfDkimResult(), n.subject(), n.snippet(), n.receivedAt(),
                        suggestion.map(Commission::commissionId).orElse(null), Level2EmailMatching.caseSuggestion(text), n.handled());
            }).toList();
        });
    }
    public List<Pending> pending() { operator.requireOperator(); return transactions.inReadOnlyTransaction(store::pending); }
    public Commission confirmCase(String commissionId, String key, CaseId request) {
        String actor = operator.requireOperator(); id(commissionId); key(key);
        if (request == null || request.caseId() == null || request.caseId().isBlank() || request.caseId().length() > 100) bad();
        if (request.emailNoticeId() != null) id(request.emailNoticeId());
        return transactions.inTransaction(() -> store.once(actor, key, "case:" + commissionId, request, Commission.class, () -> {
            var c = commission(commissionId);
            if (!c.status().equals("REQUESTED")) conflict("COMMISSION_STATE_CONFLICT");
            if (store.caseIdInUse(c, request.caseId())) conflict("COMMISSION_STATE_CONFLICT");
            if (request.emailNoticeId() != null) {
                var notice = store.lockNotice(request.emailNoticeId()).orElseThrow(() -> failure(404, "EMAIL_NOTICE_NOT_FOUND"));
                if (notice.handled()) conflict("COMMISSION_STATE_CONFLICT");
                // A suggestion is never applied. The selected commission and case ID are explicit operator input.
                // A different organisation's notice cannot silently be marked handled for this commission.
                if (!Level2EmailMatching.domainMatches(c, notice.senderDomain())) conflict("COMMISSION_STATE_CONFLICT");
                store.handleNotice(notice.emailNoticeId(), c.commissionId(), actor, now());
            }
            store.confirmCase(c, request.caseId(), actor, now());
            return commission(commissionId);
        }));
    }
    public void review(String reportId, String key, Review request) {
        String actor = operator.requireOperator(); id(reportId); key(key); validate(request);
        transactions.inReadCommittedTransaction(() -> store.once(actor, key, "review:" + reportId, request, Boolean.class, () -> {
            var preview = store.findReport(reportId).orElseThrow(() -> failure(404, "REPORT_NOT_FOUND"));
            association(preview, request.commissionId());
            var c = lockMilestoneAndCommission(request.commissionId());
            var report = store.lockReport(reportId).orElseThrow(() -> failure(404, "REPORT_NOT_FOUND"));
            association(report, c.commissionId());
            if (!report.status().equals("PENDING_REVIEW")) conflict("REPORT_STATE_CONFLICT");
            if (!store.wasOpened(reportId)) conflict("REPORT_NOT_OPENED");
            store.associateForReview(report, c);
            reviewable(c);
            if (request.decision().equals("REJECT")) {
                store.reject(report, c, actor, request.externalVerificationStatus(), now());
                return true;
            }
            confirm(report, c, request.normalizedResult(), actor, request.externalVerificationStatus());
            return true;
        }));
    }
    public StoredFile upload(String commissionId, String key, String type, long length, InputStream body) {
        String actor = operator.requireOperator(); id(commissionId); key(key);
        if (length > 10485760) throw failure(413, "FILE_TOO_LARGE");
        if (length < 1 || type == null || !Set.of("application/pdf", "image/jpeg", "image/png").contains(type) || body == null) bad();
        var existing = transactions.inReadOnlyTransaction(() -> store.existingManualUpload(actor, key, commissionId));
        if (existing.isPresent()) return new StoredFile(existing.get().fileId(), existing.get().status());
        var preview = transactions.inReadOnlyTransaction(() -> {
            var c = store.findCommission(commissionId).orElseThrow(() -> failure(404, "LEVEL2_COMMISSION_NOT_FOUND"));
            if (!Set.of("REQUESTED", "CASE_ID_CONFIRMED").contains(c.status())) conflict("COMMISSION_STATE_CONFLICT");
            return c;
        });
        var file = files.upload(commissionId, actor, key, type, length, body);
        return transactions.inTransaction(() -> store.once(actor, key, "upload:" + commissionId,
                List.of(type, length, file.fileId()), StoredFile.class, () -> {
            var c = commission(commissionId);
            if (!c.commissionId().equals(preview.commissionId()) || !Set.of("REQUESTED", "CASE_ID_CONFIRMED").contains(c.status()))
                conflict("COMMISSION_STATE_CONFLICT");
            store.bindManual(file, now());
            return new StoredFile(file.fileId(), file.status());
        }));
    }
    public void submit(String commissionId, String key, Manual request) {
        String actor = operator.requireOperator(); id(commissionId); key(key);
        if (request == null || request.normalizedResult() == null) bad();
        id(request.fileId()); verification(request.externalVerificationStatus());
        transactions.inReadCommittedTransaction(() -> store.once(actor, key, "manual:" + commissionId, request, Boolean.class, () -> {
            var c = lockMilestoneAndCommission(commissionId); reviewable(c);
            var file = store.manualFile(request.fileId(), commissionId).orElseThrow(() -> failure(400, "REPORT_FILE_NOT_UPLOADED"));
            files.verifyReady(file);
            var report = new Report(UUID.randomUUID().toString(), file.fileId(), file.reportFileHash(), "PENDING_REVIEW", c.commissionId());
            store.insertManual(report, c, file, now());
            confirm(report, c, request.normalizedResult(), actor, request.externalVerificationStatus());
            return true;
        }));
    }
    private void confirm(Report report, Commission c, InspectionSettlementResultV1 result, String actor, String verification) {
        var at = now();
        String timestamp = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'")
                .withZone(java.time.ZoneOffset.UTC).format(at);
        String resultHash = hashes.calculateResultHash(result);
        var commitment = new ReportCommitment(report.reportId(), c.contractId(), c.milestoneId(), InspectionTier.LEVEL_2,
                report.reportFileHash(), resultHash, timestamp, new ReportCommitment.ExternalIdentity(c.org(), actor));
        store.confirm(new Confirmation(report, c, result, actor, at, resultHash, hashes.calculateReportHash(commitment), verification));
    }
    private Commission lockMilestoneAndCommission(String id) {
        var c = store.findCommission(id).orElseThrow(() -> failure(404, "LEVEL2_COMMISSION_NOT_FOUND"));
        // Same database guard and order as Level 1.5; no report lock is held while waiting for it.
        milestones.lock(c.contractId(), c.milestoneId());
        return commission(id);
    }
    private static void association(Report report, String commissionId) {
        if (report.commissionId() != null && !report.commissionId().equals(commissionId)) conflict("COMMISSION_MISMATCH");
    }
    private Commission commission(String id) { return store.lockCommission(id).orElseThrow(() -> failure(404, "LEVEL2_COMMISSION_NOT_FOUND")); }
    private void reviewable(Commission c) {
        if (!Set.of("REQUESTED", "CASE_ID_CONFIRMED", "REPORT_UNDER_REVIEW").contains(c.status())) conflict("COMMISSION_STATE_CONFLICT");
        if (store.hasConfirmedReport(c)) conflict("REPORT_STATE_CONFLICT");
    }
    private static void validate(Review request) {
        if (request == null || request.decision() == null || !Set.of("APPROVE", "REJECT").contains(request.decision())) bad();
        id(request.commissionId()); verification(request.externalVerificationStatus());
        if (request.decision().equals("APPROVE") && request.normalizedResult() == null) bad();
    }
    private static void verification(String value) { if (value != null && !Set.of("VERIFIED", "NOT_VERIFIED", "NOT_AVAILABLE").contains(value)) bad(); }
    private java.time.Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }
    public static void id(String value) {
        try { if (value == null || !UUID.fromString(value).toString().equals(value)) bad(); }
        catch (IllegalArgumentException invalid) { bad(); }
    }
    private static void key(String key) { if (key == null || !key.matches("[\\x20-\\x7e]{1,255}")) bad(); }
    private static void bad() { throw failure(400, "VALIDATION_ERROR"); }
    private static void conflict(String code) { throw failure(409, code); }
    private static Level2IntakeException failure(int status, String code) { return new Level2IntakeException(status, code); }
}
