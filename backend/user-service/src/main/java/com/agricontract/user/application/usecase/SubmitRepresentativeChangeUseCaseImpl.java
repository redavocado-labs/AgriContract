package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.RepresentativeChangeCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationDocuments;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.RepresentativeChange;
import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.RepresentativeChangeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * submitRepresentativeChange (design §10.5): the new legal representative, or a member holding ADMINISTER, sends the
 * new business registration; two OPERATORs review it. The new representative is a member (newRepresentativeUserId)
 * or has no account (their email, D149). One open change per organization (409). Meanwhile the organization may ask
 * for an emergency suspension of the previous representative.
 */
@Service
@RequiredArgsConstructor
public class SubmitRepresentativeChangeUseCaseImpl implements SubmitRepresentativeChangeUseCase {

    static final String OPERATION = "SUBMIT_REPRESENTATIVE_CHANGE";

    private final UserProfileRepository users;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final OrganizationReviewRepository reviews;
    private final RepresentativeChangeRepository changes;
    private final KycDocumentRepository documents;
    private final OrganizationAuditRepository audit;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public OrganizationApplicationReceipt execute(RepresentativeChangeCommand c) {
        if (c.documentIds() == null || c.documentIds().isEmpty()
                || c.documentIds().size() > OrganizationApplication.MAX_DOCUMENTS) {
            throw new IllegalArgumentException("documentIds must list 1 to " + OrganizationApplication.MAX_DOCUMENTS
                    + " documents");
        }
        if (c.newRepresentativeUserId() == null
                && (c.newRepresentativeContact() == null || c.newRepresentativeContact().isBlank())) {
            throw new IllegalArgumentException("Give newRepresentativeUserId, or newRepresentativeContact when the new"
                    + " representative has no account");
        }
        // READ COMMITTED: the open-change check below runs after the organization lock and must see a change the
        // previous holder committed.
        return transactions.inReadCommittedTransaction(() -> {
            users.findByIdForUpdate(new UserId(c.actorId()))
                    .orElseThrow(() -> new NoSuchElementException("User not found: " + c.actorId()));
            IdempotencyStore.Outcome claimed = idempotency.claim(c.actorId(), OPERATION, c.idempotencyKey(),
                    RequestFingerprint.of(Objects.toString(c.newRepresentativeName()),
                            Objects.toString(c.newRepresentativeUserId()),
                            Objects.toString(c.newRepresentativeContact()), String.join(",", c.documentIds())));
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return OrganizationApplicationReceipt.of(idempotency.resultOf(c.actorId(), OPERATION,
                        c.idempotencyKey()).orElseThrow());
            }
            Instant now = OrganizationClock.now(clock);
            // a plain id, not the entity: the locked reads below must be the first to load the rows
            String organizationId = memberships.organizationIdOf(c.actorId())
                    .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + c.actorId()));
            // Two members submitting at once: the second waits here and then sees the first change open (409). Lock
            // order: organization before any membership row.
            Organization organization = organizations.lockById(organizationId).orElseThrow();
            OrganizationMembership caller = memberships.lockByUser(c.actorId())
                    .filter(m -> m.getOrganizationId().equals(organizationId))
                    .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + c.actorId()));
            boolean callerIsTheNewRepresentative = c.actorId().equals(c.newRepresentativeUserId());
            if (!callerIsTheNewRepresentative
                    && !caller.permissionsInEffect(now).contains(OrganizationPermission.ADMINISTER)) {
                throw new OrganizationPermissionDeniedException("Only the new legal representative or a member"
                        + " holding ADMINISTER can submit a change of representative");
            }
            if (c.newRepresentativeUserId() != null && memberships.findByUser(c.newRepresentativeUserId())
                    .filter(m -> m.getOrganizationId().equals(organization.getOrganizationId()))
                    .filter(m -> m.getStatus() == MembershipStatus.ACTIVE).isEmpty()) {
                throw new IllegalArgumentException("newRepresentativeUserId must be an active member of the"
                        + " organization; give newRepresentativeContact when the new representative has no account");
            }
            if (reviews.existsOpen(OrganizationReviewKind.REPRESENTATIVE_CHANGE, organization.getOrganizationId())) {
                throw new OrganizationApplicationConflictException("A change of representative of this organization"
                        + " is already in review");
            }
            OrganizationDocuments.requireReady(documents, c.actorId(), c.documentIds());
            OrganizationReview review = OrganizationReview.ofRepresentativeChange(UUID.randomUUID().toString(),
                    organization.getTaxCode(), organization.getOrganizationId(), c.actorId(), now);
            reviews.insert(review);
            RepresentativeChange change = new RepresentativeChange(UUID.randomUUID().toString(),
                    review.getReviewId(), organization.getOrganizationId(), c.actorId(),
                    c.newRepresentativeName().trim(), c.newRepresentativeUserId(),
                    c.newRepresentativeUserId() == null ? c.newRepresentativeContact().trim() : null,
                    c.documentIds(), now);
            changes.insert(change);
            audit.append(new OrganizationAuditEvent(c.actorId(), organization.getTradingRole().name(),
                    "REPRESENTATIVE_CHANGE_SUBMITTED", organization.getOrganizationId(), null, review.getReviewId(),
                    null, Map.of("newRepresentativeName", change.newRepresentativeName(),
                    "documentIds", change.documentIds()), now));
            idempotency.recordResult(c.actorId(), OPERATION, c.idempotencyKey(), change.changeId());
            return OrganizationApplicationReceipt.of(change.changeId());
        });
    }
}
