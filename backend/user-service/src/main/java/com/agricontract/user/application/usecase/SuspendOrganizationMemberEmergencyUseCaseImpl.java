package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.EmergencySuspensionCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.ActingStaff;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * suspendOrganizationMemberEmergency (design §10.5): one OPERATOR suspends a member at once, on a REPRESENTATIVE_REQUEST
 * the OPERATOR verified (APPROVED) or while a REPRESENTATIVE_CHANGE of that organization is in review. It only reduces
 * rights, so no checker. Already suspended is a no-op; audited with the request reference and the reason.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SuspendOrganizationMemberEmergencyUseCaseImpl implements SuspendOrganizationMemberEmergencyUseCase {

    static final String OPERATION = "SUSPEND_ORGANIZATION_MEMBER";

    private final OrganizationReviewRepository reviews;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuditRepository audit;
    private final UserProfileRepository users;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(EmergencySuspensionCommand c) {
        transactions.inTransaction(() -> {
            ActingStaff.requireUnlocked(users, c.actorId());
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(c.organizationId(), c.userId(), c.reviewId(), c.reason().trim()));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return;
            }
            OrganizationReview review = reviews.findById(c.reviewId())
                    .orElseThrow(() -> OrganizationNotFoundException.review(c.reviewId()));
            if (!c.organizationId().equals(review.getExistingOrganizationId()) || !grounds(review)) {
                throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                        "The review is not a verified representative request, or a change of representative in"
                                + " review, of this organization");
            }
            OrganizationMembership member = memberships.lockByUser(c.userId())
                    .filter(m -> m.getOrganizationId().equals(c.organizationId()))
                    .orElseThrow(() -> OrganizationNotFoundException.member(c.organizationId(), c.userId()));
            Instant now = OrganizationClock.now(clock);
            if (!member.suspend(c.reason().trim(), now)) {
                return;
            }
            memberships.update(member);
            audit.append(new OrganizationAuditEvent(c.actorId(), "OPERATOR", "MEMBER_SUSPENDED_EMERGENCY",
                    c.organizationId(), null, c.reviewId(), c.reason().trim(),
                    Map.of("memberUserId", c.userId(), "reviewKind", review.getKind().name()), now));
            log.info("event=organization_member_suspended organizationId={} member={} reviewId={} operator={}",
                    c.organizationId(), c.userId(), c.reviewId(), c.actorId());
        });
    }

    private static boolean grounds(OrganizationReview review) {
        return switch (review.getKind()) {
            case REPRESENTATIVE_REQUEST -> review.getStage() == OrganizationReviewStage.APPROVED;
            case REPRESENTATIVE_CHANGE -> !review.isDecided();
            default -> false;
        };
    }
}
