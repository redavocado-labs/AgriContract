package com.agricontract.user.application.service;

import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * design §13.1 (D141): when a staff account is locked, every organization review step it proposed that still waits
 * for a second OPERATOR is cancelled with PROPOSER_LOCKED, in the lock's own transaction. Another OPERATOR proposes
 * again; unlocking restores nothing. Called by LockStaffAccountUseCaseImpl; must run inside its transaction.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationReviewsOfLockedStaff {

    private final OrganizationReviewRepository reviews;
    private final OrganizationAuditRepository audit;

    /** @return the cancelled reviews' ids */
    public List<String> cancelProposals(String lockedUserId, String adminId, Instant now) {
        List<OrganizationReview> waiting = reviews.lockWaitingCheckerByMaker(lockedUserId);
        for (OrganizationReview review : waiting) {
            if (review.cancelProposalOfLockedMaker(lockedUserId)) {
                reviews.update(review);
                audit.append(new OrganizationAuditEvent(adminId, "ADMIN", "REVIEW_PROPOSAL_CANCELLED",
                        review.getExistingOrganizationId(), review.getApplicationId(), review.getReviewId(),
                        OrganizationReview.PROPOSER_LOCKED, Map.of("makerOperatorId", lockedUserId), now));
            }
        }
        List<String> cancelled = waiting.stream().map(OrganizationReview::getReviewId).toList();
        if (!cancelled.isEmpty()) {
            log.info("event=organization_review_proposals_cancelled reason=PROPOSER_LOCKED maker={} reviews={}",
                    lockedUserId, cancelled);
        }
        return cancelled;
    }
}
