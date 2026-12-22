package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationReviewViews;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * downloadOrganizationReviewDocument: only a file listed on that review, read-audited before it is handed out.
 * Application and change files are the applicant's KYC documents; a public representative request's files belong to
 * no account, so their scan result is read from the file events this service records.
 */
@Service
@RequiredArgsConstructor
public class DownloadOrganizationReviewDocumentUseCaseImpl implements DownloadOrganizationReviewDocumentUseCase {

    private final OrganizationReviewRepository reviews;
    private final OrganizationReviewViews views;
    private final KycDocumentRepository documents;
    private final ProcessedFileEventRepository fileEvents;
    private final KycDocumentFiles kycFiles;
    private final KycFileStore fileStore;
    private final ReadAuditRepository readAudit;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public KycDocumentFile execute(String actorId, String actorRole, String reviewId, String documentId) {
        OrganizationReview review = reviews.findById(reviewId)
                .orElseThrow(() -> OrganizationNotFoundException.review(reviewId));
        if (!views.documentIds(review).contains(documentId)) {
            throw OrganizationNotFoundException.document(documentId);
        }
        if (review.getKind() == OrganizationReviewKind.REPRESENTATIVE_REQUEST) {
            ProcessedFileEventRepository.RecordedScan scan = transactions.inTransaction(
                    () -> fileEvents.lockScanOf(documentId)).orElseThrow(() -> new KycDocumentConflictException(
                    KycDocumentConflictException.FILE_NOT_READY, "The file is still being scanned"));
            if (!scan.ready()) {
                throw new KycDocumentConflictException(KycDocumentConflictException.FILE_REJECTED,
                        "The scan refused the file");
            }
            audit(actorId, actorRole, documentId);
            KycFileStore.FileContent content = fileStore.open(documentId);
            String extension = content.contentType().startsWith("image/") ? "." + content.contentType().substring(6)
                    : ".pdf";
            return new KycDocumentFile("representative-request-" + documentId + extension, content.contentType(),
                    content.contentLength(), content.body());
        }
        KycDocument document = documents.findActive(review.getApplicantUserId(), documentId)
                .orElseThrow(() -> OrganizationNotFoundException.document(documentId));
        if (!document.isReady()) {
            throw new KycDocumentConflictException(KycDocumentConflictException.FILE_NOT_READY,
                    "The document is not READY: " + document.getStatus());
        }
        audit(actorId, actorRole, documentId);
        return kycFiles.open(document);
    }

    // Fail-closed: no audit row, no file (503 READ_AUDIT_UNAVAILABLE).
    private void audit(String actorId, String actorRole, String documentId) {
        readAudit.append(ReadAuditEntry.kycDocumentRead(actorId, actorRole, documentId, OrganizationClock.now(clock)));
    }
}
