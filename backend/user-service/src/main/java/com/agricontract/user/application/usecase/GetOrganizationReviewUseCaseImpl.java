package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationReviewViews;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.ReadAuditEntry;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.ReadAuditRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;

// getOrganizationReview: every read is read-audited before the file is handed out, fail-closed like the KYC reads
// (data-governance §8): no audit row, no data (503 READ_AUDIT_UNAVAILABLE).
@Service
@RequiredArgsConstructor
public class GetOrganizationReviewUseCaseImpl implements GetOrganizationReviewUseCase {

    private final OrganizationReviewRepository reviews;
    private final ReadAuditRepository readAudit;
    private final OrganizationReviewViews views;
    private final Clock clock;

    @Override
    public OrganizationReviewResponse execute(String actorId, String actorRole, String reviewId) {
        OrganizationReview review = reviews.findById(reviewId)
                .orElseThrow(() -> OrganizationNotFoundException.review(reviewId));
        readAudit.append(ReadAuditEntry.organizationReviewRead(actorId, actorRole, reviewId,
                OrganizationClock.now(clock)));
        return views.view(review);
    }
}
