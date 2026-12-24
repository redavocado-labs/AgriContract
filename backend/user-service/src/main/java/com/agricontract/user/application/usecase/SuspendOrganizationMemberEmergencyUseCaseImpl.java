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
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.RepresentativeRequest;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.RepresentativeRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * suspendOrganizationMemberEmergency (design §10.5): one OPERATOR suspends a member at once, on a REPRESENTATIVE_REQUEST
 * the OPERATOR verified (APPROVED) or while a REPRESENTATIVE_CHANGE of that organization is in review. It only reduces
 * rights, so no checker. A change suspends only the current representative and its decision ends the suspension; a
 * request from a notice link suspends only the member it names (409 otherwise). Already suspended is a no-op, except
 * that a request takes over a suspension made on a change, so the change no longer ends it; audited with the request
 * reference and the reason.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SuspendOrganizationMemberEmergencyUseCaseImpl implements SuspendOrganizationMemberEmergencyUseCase {

    static final String OPERATION = "SUSPEND_ORGANIZATION_MEMBER";

    private final OrganizationReviewRepository reviews;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final RepresentativeRequestRepository requests;
    private final OrganizationAuditRepository audit;
    private final UserProfileRepository users;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public void execute(EmergencySuspensionCommand c) {
        transactions.inTransaction(() -> {
            ActingStaff.requireUnlockedForUpdate(users, c.actorId());
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(c.organizationId(), c.userId(), c.reviewId(), c.reason().trim()));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return;
            }
            // Lock order: review, organization, membership. The review row keeps a decision of the change from
            // passing this suspension by; the organization row keeps the representative from changing meanwhile.
            OrganizationReview review = reviews.lockById(c.reviewId())
                    .orElseThrow(() -> OrganizationNotFoundException.review(c.reviewId()));
            if (!c.organizationId().equals(review.getExistingOrganizationId()) || !grounds(review)) {
                throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                        "The review is not a verified representative request, or a change of representative in"
                                + " review, of this organization");
            }
            Organization organization = organizations.lockById(c.organizationId())
                    .orElseThrow(() -> OrganizationNotFoundException.organization(c.organizationId()));
            requireTarget(review, organization, c.userId());
            OrganizationMembership member = memberships.lockByUser(c.userId())
                    .filter(m -> m.getOrganizationId().equals(c.organizationId()))
                    .orElseThrow(() -> OrganizationNotFoundException.member(c.organizationId(), c.userId()));
            Instant now = OrganizationClock.now(clock);
            if (!member.suspend(c.reason().trim(), review.getReviewId(), review.getKind(), now)) {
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

    /**
     * Who the review allows to suspend (design §10.5): on a change of representative only the current (previous)
     * representative; on a request from a notice link only the member it names. A request without one leaves the
     * member to the OPERATOR.
     */
    private void requireTarget(OrganizationReview review, Organization organization, String userId) {
        String allowed = switch (review.getKind()) {
            case REPRESENTATIVE_CHANGE -> Objects.requireNonNullElse(organization.getLegalRepresentativeUserId(), "");
            case REPRESENTATIVE_REQUEST -> requests.findByReview(review.getReviewId())
                    .map(RepresentativeRequest::memberUserId).orElse(null);
            default -> "";
        };
        if (allowed != null && !allowed.equals(userId)) {
            throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                    review.getKind() == OrganizationReviewKind.REPRESENTATIVE_CHANGE
                            ? "A change of representative suspends only the current legal representative"
                            : "This representative request names another member");
        }
    }

    private static boolean grounds(OrganizationReview review) {
        return switch (review.getKind()) {
            case REPRESENTATIVE_REQUEST -> review.getStage() == OrganizationReviewStage.APPROVED;
            case REPRESENTATIVE_CHANGE -> !review.isDecided();
            default -> false;
        };
    }
}
