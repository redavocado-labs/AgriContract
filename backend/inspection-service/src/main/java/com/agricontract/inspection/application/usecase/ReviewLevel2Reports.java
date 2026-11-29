package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.port.Level2IntakeStore.*;
import com.agricontract.inspection.domain.model.InspectionSettlementResultV1;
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
    private final Level2ReviewContracts.CurrentContext context;
    private final Level2ReviewContracts.HashComposition hashContract;
    private final ManualFiles files;
    private final Clock clock;
    public ReviewLevel2Reports(Level2IntakeStore store, TransactionRunner transactions, Level2ReviewContracts.Operator operator,
            Level2ReviewContracts.CurrentContext context, Level2ReviewContracts.HashComposition hashContract, ManualFiles files, Clock clock) {
        this.store = store; this.transactions = transactions; this.operator = operator;
        this.context = context; this.hashContract = hashContract; this.files = files; this.clock = clock;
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
        transactions.inTransaction(() -> store.once(actor, key, "review:" + reportId, request, Boolean.class, () -> {
            var report = store.lockReport(reportId).orElseThrow(() -> failure(404, "REPORT_NOT_FOUND"));
            if (report.commissionId() != null && !report.commissionId().equals(request.commissionId())) conflict("COMMISSION_MISMATCH");
            if (!report.status().equals("PENDING_REVIEW")) conflict("REPORT_STATE_CONFLICT");
            var c = commission(request.commissionId());
            reviewable(c);
            context.requireReviewable(c);
            if (request.decision().equals("REJECT")) {
                store.reject(report, c, actor, request.externalVerificationStatus(), now());
                return true;
            }
            hashContract.requireApprovedEncoding();
            // No confirmation or outbox append can precede the approved Level 2 hash contract.
            throw failure(503, "DEPENDENCY_UNAVAILABLE");
        }));
    }
    public ReportFileStore.StoredFile upload(String commissionId, String key, String type, long length, InputStream body) {
        String actor = operator.requireOperator(); id(commissionId); key(key);
        if (length > 10485760) throw failure(413, "FILE_TOO_LARGE");
        if (length < 1 || type == null || !Set.of("application/pdf", "image/jpeg", "image/png").contains(type) || body == null) bad();
        // A bounded buffer lets the durable key include the bytes even when file-service replays a response.
        byte[] bytes;
        try {
            bytes = body.readNBytes((int) length + 1);
            if (bytes.length != length) throw failure(400, "VALIDATION_ERROR");
        } catch (java.io.IOException invalid) { throw failure(400, "VALIDATION_ERROR"); }
        String fileHash = com.agricontract.inspection.domain.service.InspectionHashes.calculateFileHash(bytes);
        return transactions.inTransaction(() -> store.once(actor, key, "upload:" + commissionId,
                List.of(type, length, fileHash), ReportFileStore.StoredFile.class, () -> {
            var c = commission(commissionId);
            if (!Set.of("REQUESTED", "CASE_ID_CONFIRMED").contains(c.status())) conflict("COMMISSION_STATE_CONFLICT");
            var file = files.upload(commissionId, actor, key, type, length, new java.io.ByteArrayInputStream(bytes));
            if (!fileHash.equals(file.reportFileHash())) throw failure(503, "DEPENDENCY_UNAVAILABLE");
            store.bindManual(file, now());
            return new ReportFileStore.StoredFile(file.fileId(), file.status());
        }));
    }
    public void submit(String commissionId, String key, Manual request) {
        String actor = operator.requireOperator(); id(commissionId); key(key);
        if (request == null || request.normalizedResult() == null) bad();
        id(request.fileId()); verification(request.externalVerificationStatus());
        transactions.inTransaction(() -> store.once(actor, key, "manual:" + commissionId, request, Boolean.class, () -> {
            var c = commission(commissionId); reviewable(c);
            var file = store.manualFile(request.fileId(), commissionId).orElseThrow(() -> failure(400, "REPORT_FILE_NOT_UPLOADED"));
            files.verifyReady(file);
            context.requireReviewable(c);
            hashContract.requireApprovedEncoding();
            throw failure(503, "DEPENDENCY_UNAVAILABLE");
        }));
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
