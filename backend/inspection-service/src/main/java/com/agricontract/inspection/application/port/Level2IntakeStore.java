package com.agricontract.inspection.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Additive Level 2 operations on the existing inspection_report and #266 commission storage. */
public interface Level2IntakeStore {
    record Email(String senderDomain, String spfDkimResult, String subject, String receivedAt) {}
    record Commission(String commissionId, String contractId, String milestoneId, String org, String status,
                      String requestedAt, String reportDueAt, String caseId, String requestEmail) {}
    record Notice(String emailNoticeId, String senderDomain, String spfDkimResult, String subject, String snippet,
                  String receivedAt, String suggestedCommissionId, String suggestedCaseId, boolean handled) {}
    record Pending(String reportId, String fileId, String reportFileHash, String receivedAt, String senderDomain,
                   String spfDkimResult, String subject, String commissionId, String contractId, String milestoneId) {}
    record Report(String reportId, String fileId, String reportFileHash, String status, String commissionId) {}
    record ManualFile(String fileId, String commissionId, String uploadedBy, String reportFileHash, String status) {}
    record Confirmation(Report report, Commission commission,
                        com.agricontract.inspection.domain.model.InspectionSettlementResultV1 result,
                        String operatorId, Instant confirmedAt, String resultHash, String reportHash, String verification) {}

    // Claim and write are in the same caller-owned transaction. Rollback releases the receipt.
    boolean claimFile(String fileId, String eventId);
    void insertPending(String reportId, String fileId, String hash, Email email, String sourceJson, Commission match);
    void insertNotice(String eventId, Email email, String snippet, String sourceJson);
    List<Commission> matchingCandidates(String status);
    List<Notice> notices(boolean handled);
    List<Pending> pending();
    Optional<Commission> lockCommission(String commissionId);
    Optional<Commission> findCommission(String commissionId);
    Optional<Report> findReport(String reportId);
    Optional<Report> lockReport(String reportId);
    Optional<Notice> lockNotice(String noticeId);
    boolean hasConfirmedReport(Commission commission);
    boolean caseIdInUse(Commission commission, String caseId);
    void confirmCase(Commission commission, String caseId, String actor, Instant at);
    void handleNotice(String noticeId, String commissionId, String actor, Instant at);
    void reject(Report report, Commission commission, String actor, String verification, Instant at);
    void associateForReview(Report report, Commission commission);
    void confirm(Confirmation confirmation);
    void insertManual(Report report, Commission commission, ManualFile file, Instant at);
    void bindManual(ManualFile file, Instant at);
    Optional<ManualFile> existingManualUpload(String actor, String key, String commissionId);
    Optional<ManualFile> manualFile(String fileId, String commissionId);
    <T> T once(String actor, String key, String operation, Object request, Class<T> responseType, Supplier<T> action);
}
