package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationReviewDecisions;
import com.agricontract.user.application.service.OrganizationReviewViews;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * approveOrganizationReview, the checker step: a different OPERATOR from the maker (409 SAME_OPERATOR) approves or
 * sends the proposal back. A proposal cancelled because its maker was locked (PROPOSER_LOCKED) is no longer waiting:
 * 409 ORGANIZATION_REVIEW_STATE_CONFLICT. Approval and its effects (organization, membership, application status,
 * audit) commit together.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApproveOrganizationReviewUseCaseImpl implements ApproveOrganizationReviewUseCase {

    static final String OPERATION = "APPROVE_ORGANIZATION_REVIEW";

    private final OrganizationReviewRepository reviews;
    private final OrganizationReviewDecisions decisions;
    private final OrganizationReviewViews views;
    private final OrganizationAuditRepository audit;
    private final UserProfileRepository users;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public OrganizationReviewResponse execute(ApproveOrganizationReviewCommand c) {
        OrganizationReview decided = transactions.inTransaction(() -> {
            ActingStaff.requireUnlockedForUpdate(users, c.actorId());
            OrganizationReview review = reviews.lockById(c.reviewId())
                    .orElseThrow(() -> OrganizationNotFoundException.review(c.reviewId()));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(c.reviewId(), Boolean.toString(c.approve()), Objects.toString(c.note()),
                            Objects.toString(c.overrideReason())));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return review;
            }
            String maker = review.getMakerOperatorId();
            Instant now = OrganizationClock.now(clock);
            review.decide(c.actorId(), c.approve(), c.note(), c.overrideReason(), now);
            if (review.getStage() == OrganizationReviewStage.APPROVED) {
                switch (review.getKind()) {
                    case APPLICATION -> decisions.applicationApproved(review, c.actorId(), now);
                    case REPRESENTATIVE_CHANGE -> decisions.representativeChanged(review, c.actorId(), now);
                    case AUTHORIZATION -> decisions.authorizationApproved(review, c.actorId(), now);
                    case PROFILE_CHANGE -> decisions.profileChanged(review, c.actorId(), now);
                    default -> throw new IllegalStateException("No checker step for " + review.getKind());
                }
            }
            reviews.update(review);
            Map<String, Object> details = new HashMap<>();
            details.put("approve", c.approve());
            details.put("makerOperatorId", maker);
            if (c.note() != null) {
                details.put("note", c.note());
            }
            audit.append(new OrganizationAuditEvent(c.actorId(), "OPERATOR",
                    c.approve() ? "REVIEW_APPROVED" : "REVIEW_SENT_BACK", review.getExistingOrganizationId(),
                    review.getApplicationId(), review.getReviewId(), review.getOverrideReason(), details, now));
            log.info("event=organization_review_decided reviewId={} approve={} checker={} maker={}",
                    review.getReviewId(), c.approve(), c.actorId(), maker);
            return reviews.findById(review.getReviewId()).orElseThrow();
        });
        return views.view(decided);
    }
}
