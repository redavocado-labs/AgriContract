package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AddApplicationDocumentsCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationDocuments;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationApplicationStatus;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import com.agricontract.user.domain.model.vo.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * addOrganizationApplicationDocuments: answers NEEDS_MORE_DOCUMENTS; the application goes back to SUBMITTED and its
 * review back to the makers. Another applicant's application is 404; one not waiting for documents 409.
 */
@Service
@RequiredArgsConstructor
public class AddOrganizationApplicationDocumentsUseCaseImpl implements AddOrganizationApplicationDocumentsUseCase {

    static final String OPERATION = "ADD_ORGANIZATION_APPLICATION_DOCUMENTS";

    private final OrganizationApplicationRepository applications;
    private final OrganizationReviewRepository reviews;
    private final KycDocumentRepository documents;
    private final UserProfileRepository users;
    private final OrganizationAuditRepository audit;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(AddApplicationDocumentsCommand c) {
        if (c.documentIds() == null || c.documentIds().isEmpty()
                || c.documentIds().size() > OrganizationApplication.MAX_DOCUMENTS) {
            throw new IllegalArgumentException("documentIds must list 1 to " + OrganizationApplication.MAX_DOCUMENTS
                    + " documents");
        }
        transactions.inTransaction(() -> {
            // The profile lock first, like deleteMyKycDocument: a document is never attached while it is removed.
            users.findByIdForUpdate(new UserId(c.actorId()))
                    .orElseThrow(() -> new NoSuchElementException("User not found: " + c.actorId()));
            OrganizationApplication application = applications.lockById(c.applicationId())
                    .filter(a -> a.getApplicantUserId().equals(c.actorId()))
                    .orElseThrow(() -> OrganizationNotFoundException.application(c.applicationId()));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(c.applicationId(), String.join(",", c.documentIds())));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return;
            }
            if (application.getStatus() != OrganizationApplicationStatus.NEEDS_MORE_DOCUMENTS) {
                throw new OrganizationApplicationConflictException("The application is " + application.getStatus()
                        + "; documents are added only when the OPERATOR asked for them");
            }
            OrganizationDocuments.requireReady(documents, c.actorId(), c.documentIds());
            List<String> added = application.addDocuments(c.documentIds());
            OrganizationReview review = reviews.findByApplication(application.getApplicationId())
                    .flatMap(r -> reviews.lockById(r.getReviewId()))
                    .orElseThrow(() -> new IllegalStateException("No review for application "
                            + application.getApplicationId()));
            review.documentsAdded();
            applications.update(application);
            reviews.update(review);
            Instant now = OrganizationClock.now(clock);
            audit.append(new OrganizationAuditEvent(c.actorId(), application.getTradingRole().name(), "APPLICATION_DOCUMENTS_ADDED",
                    review.getExistingOrganizationId(), application.getApplicationId(), review.getReviewId(), null,
                    Map.of("documentIds", added), now));
        });
    }
}
