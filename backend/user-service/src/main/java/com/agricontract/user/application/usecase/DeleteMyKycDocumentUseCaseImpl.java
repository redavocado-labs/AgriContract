package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.NoSuchElementException;

/**
 * deleteMyKycDocument (#748): only before the profile is verified. Under the profile row lock the bytes are deleted
 * in file-service (idempotent, so a retry after a failed commit finishes it) and the row is marked removed. The
 * profile version is bumped too: a verify that read the documents before this removal then loses its optimistic
 * lock, so a profile is never verified on a BUSINESS_LICENSE removed meanwhile. A document attached to an
 * organization application or change of representative that is not REJECTED is evidence (design §10.7): 409
 * DOCUMENT_IN_USE.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeleteMyKycDocumentUseCaseImpl implements DeleteMyKycDocumentUseCase {

    private final UserProfileRepository userProfileRepository;
    private final KycDocumentRepository documents;
    private final OrganizationReviewRepository organizationReviews;
    private final KycFileStore fileStore;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public void execute(String userId, String documentId) {
        transactionRunner.inTransaction(() -> {
            UserProfile profile = userProfileRepository.findByIdForUpdate(new UserId(userId))
                    .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
            KycDocument document = documents.findActive(userId, documentId)
                    .orElseThrow(() -> new KycDocumentNotFoundException(documentId));
            if (profile.getVerificationStatus() == VerificationStatus.VERIFIED) {
                throw new KycDocumentConflictException(KycDocumentConflictException.PROFILE_VERIFIED,
                        "The profile is verified; its KYC documents can no longer change");
            }
            // Attaching a document takes the same profile lock first, so no application can pick it up meanwhile.
            if (organizationReviews.documentInUse(documentId)) {
                throw new KycDocumentConflictException(KycDocumentConflictException.DOCUMENT_IN_USE,
                        "The document is evidence of an organization application or change of representative that"
                                + " is in review or approved");
            }
            fileStore.delete(document.getDocumentId());
            document.remove(Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
            documents.update(document);
            userProfileRepository.bumpVersion(new UserId(userId));
        });
        log.info("event=kyc_document_removed userId={} documentId={}", userId, documentId);
    }
}
