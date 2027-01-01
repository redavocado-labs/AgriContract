package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.application.dto.KycDocumentUpload;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.exception.DuplicateKycDocumentException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.ProcessedFileEventRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

/**
 * uploadMyKycDocument (#748). Allowed while the profile is PENDING or REJECTED, at most 10 documents. The checks run
 * under the profile row lock before the body is streamed to file-service and again when the document is recorded,
 * since the profile may be verified meanwhile; a file stored but not recorded is never confirmed attached, so
 * file-service orphan-cleans it. A repeat of the Idempotency-Key answers the recorded document, whatever happened
 * since. The document is confirmed attached after it is committed, on every answer, so a retry finishes a confirmation
 * that failed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadKycDocumentUseCaseImpl implements UploadKycDocumentUseCase {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "application/pdf");

    private final UserProfileRepository userProfileRepository;
    private final KycDocumentRepository documents;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final ProcessedFileEventRepository processedFileEvents;
    private final KycFileStore fileStore;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public KycDocumentResponse execute(KycDocumentUpload upload) {
        String contentType = validate(upload);
        String key = KycDocumentFiles.requireKey(upload.idempotencyKey());

        // forgotten: the check after the file is stored must read the membership and organization as they are by then
        Optional<KycDocument> replayed = transactionRunner.inForgottenRead(
                () -> admit(upload.userId(), upload.type(), key));
        if (replayed.isPresent()) {
            return attached(replayed.get());
        }

        KycFileStore.StoredFile stored = fileStore.store(upload.userId(), key, contentType, upload.contentLength(),
                upload.body());
        KycDocument recorded;
        try {
            recorded = transactionRunner.inTransaction(() -> admit(upload.userId(), upload.type(), key)
                    .orElseGet(() -> record(upload, key, contentType, stored)));
        } catch (DuplicateKycDocumentException e) {
            // a concurrent request with the same key recorded it first
            recorded = documents.findByUserAndKey(upload.userId(), key).orElseThrow(() -> e);
        }
        log.info("event=kyc_document_uploaded userId={} documentId={} type={} status={}", upload.userId(),
                recorded.getDocumentId(), recorded.getType(), recorded.getStatus());
        return attached(recorded);
    }

    /** The document already recorded for this key, or empty when a new one may be added. */
    private Optional<KycDocument> admit(String userId, KycDocumentType type, String key) {
        UserProfile profile = userProfileRepository.findByIdForUpdate(new UserId(userId))
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
        Optional<KycDocument> existing = documents.findByUserAndKey(userId, key);
        if (existing.isPresent()) {
            return existing;
        }
        if (profile.getVerificationStatus() == VerificationStatus.VERIFIED && !memberEvidence(userId, type)) {
            throw new KycDocumentConflictException(KycDocumentConflictException.PROFILE_VERIFIED,
                    "The profile is verified; its KYC documents can no longer change");
        }
        if (documents.countActive(userId) >= KycDocument.MAX_ACTIVE_PER_PROFILE) {
            throw new KycDocumentConflictException(KycDocumentConflictException.LIMIT_REACHED,
                    "At most " + KycDocument.MAX_ACTIVE_PER_PROFILE + " KYC documents; remove one first");
        }
        return Optional.empty();
    }

    // uploadMyKycDocument (review 02/12): after VERIFIED a member of a VERIFIED organization still sends the letter
    // and other files a change of representative needs (#836); the business registration stays 409.
    private boolean memberEvidence(String userId, KycDocumentType type) {
        if (type != KycDocumentType.AUTHORIZATION_LETTER && type != KycDocumentType.OTHER) {
            return false;
        }
        return memberships.findByUser(userId)
                .flatMap(m -> organizations.findById(m.getOrganizationId()))
                .filter(Organization::isVerified).isPresent();
    }

    // Inserted before its scan result is read, in the order the scan consumer locks (document, then event), so the
    // two never miss each other: a result recorded earlier, or file-service's terminal status on a retried store.
    private KycDocument record(KycDocumentUpload upload, String key, String contentType,
                               KycFileStore.StoredFile stored) {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        KycDocument document = KycDocument.uploaded(stored.fileId(), upload.userId(), upload.type(), contentType,
                upload.contentLength(), key, now);
        documents.insert(document);
        Optional<ProcessedFileEventRepository.RecordedScan> scan = processedFileEvents.lockScanOf(stored.fileId())
                .or(() -> switch (stored.status()) {
                    case "READY" -> Optional.of(new ProcessedFileEventRepository.RecordedScan(true, null));
                    case "FAILED" -> Optional.of(new ProcessedFileEventRepository.RecordedScan(false, null));
                    default -> Optional.empty();
                });
        if (scan.isPresent() && document.scanned(scan.get().ready(), scan.get().failureReason(), now)) {
            documents.update(document);
        }
        return document;
    }

    private KycDocumentResponse attached(KycDocument document) {
        fileStore.confirmAttached(document.getDocumentId());
        return KycDocumentResponse.from(document);
    }

    /** The contract's 400/413 before anything is read from the body. */
    static String validate(KycDocumentUpload upload) {
        if (upload.type() == null) {
            throw new KycFileInvalidException("type is required: BUSINESS_LICENSE, AUTHORIZATION_LETTER or OTHER");
        }
        if (upload.contentLength() < 1) {
            throw new KycFileInvalidException("Content-Length is required");
        }
        if (upload.contentLength() > MAX_BYTES) {
            throw new KycFileTooLargeException();
        }
        String type = upload.contentType() == null ? "" : upload.contentType().split(";")[0].trim().toLowerCase();
        if (!CONTENT_TYPES.contains(type)) {
            throw new KycFileInvalidException("Content-Type must be image/jpeg, image/png or application/pdf");
        }
        return type;
    }
}
