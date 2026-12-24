package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationReviewDecisions;
import com.agricontract.user.application.service.OrganizationReviewViews;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.ReviewProposal;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * proposeOrganizationReviewDecision, the maker step. APPROVE waits for a second OPERATOR; REQUEST_DOCUMENTS, REJECT
 * and SEND_TO_ENHANCED_REVIEW take effect at once. A locked OPERATOR is refused (403 STAFF_ACCOUNT_LOCKED). The
 * OPERATOR's own profile row is locked first and held for the whole step, so a concurrent lock of this OPERATOR
 * (PROPOSER_LOCKED) either commits first and this step gets 403, or waits for it and then cancels the proposal it
 * made.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProposeOrganizationReviewDecisionUseCaseImpl implements ProposeOrganizationReviewDecisionUseCase {

    static final String OPERATION = "PROPOSE_ORGANIZATION_REVIEW";

    private final OrganizationReviewRepository reviews;
    private final OrganizationReviewDecisions decisions;
    private final OrganizationReviewViews views;
    private final OrganizationAuditRepository audit;
    private final UserProfileRepository users;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public OrganizationReviewResponse execute(ProposeOrganizationReviewCommand c) {
        OrganizationReview decided = transactions.inTransaction(() -> {
            ActingStaff.requireUnlockedForUpdate(users, c.actorId());
            OrganizationReview review = reviews.lockById(c.reviewId())
                    .orElseThrow(() -> OrganizationNotFoundException.review(c.reviewId()));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(c.reviewId(), c.proposal().toString()));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return review;
            }
            if (review.getKind() == OrganizationReviewKind.AUTHORIZATION) {
                // authorization letters of existing members arrive with #837
                throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                        review.getKind() + " reviews are not handled yet");
            }
            Instant now = OrganizationClock.now(clock);
            ReviewProposal proposal = c.proposal();
            review.propose(c.actorId(), proposal, now);
            switch (proposal.outcome()) {
                case REQUEST_DOCUMENTS -> decisions.documentsRequested(review);
                case REJECT -> {
                    if (review.getKind() == OrganizationReviewKind.REPRESENTATIVE_CHANGE) {
                        decisions.representativeChangeRejected(review, c.actorId(), now);
                    } else {
                        decisions.applicationRejected(review, now);
                    }
                }
                case APPROVE -> {
                    if (review.getKind() == OrganizationReviewKind.REPRESENTATIVE_REQUEST) {
                        decisions.representativeRequestVerified(review, c.actorId(), now);
                    }
                }
                default -> { }
            }
            reviews.update(review);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("outcome", proposal.outcome().name());
            details.put("checks", proposal.checks().stream().map(check -> Map.of("subject", check.subject().name(),
                    "source", check.source(), "result", check.result().name(),
                    "checkedAt", check.checkedAt().toString())).toList());
            details.put("requestedDocuments", proposal.requestedDocuments());
            audit.append(new OrganizationAuditEvent(c.actorId(), "OPERATOR", "REVIEW_PROPOSED",
                    review.getExistingOrganizationId(), review.getApplicationId(), review.getReviewId(),
                    proposal.reason(), details, now));
            log.info("event=organization_review_proposed reviewId={} outcome={} maker={}", review.getReviewId(),
                    proposal.outcome(), c.actorId());
            return reviews.findById(review.getReviewId()).orElseThrow();
        });
        return views.view(decided);
    }
}
