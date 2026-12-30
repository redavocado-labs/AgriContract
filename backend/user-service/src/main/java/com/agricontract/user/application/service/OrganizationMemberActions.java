package com.agricontract.user.application.service;

import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.port.IdempotencyStore;
import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.function.Function;

/**
 * One action of a member on their own organization (#837), once per Idempotency-Key. The organization's row is locked
 * before anything is read, so two administrators acting at once are served one after the other and each action checks
 * the caller's permission as it is at that moment (design §10.3), not as it was when the request arrived. Members,
 * invitations and letters change only under this lock.
 */
@Component
@RequiredArgsConstructor
public class OrganizationMemberActions {

    private final UserProfileRepository users;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final OrganizationAuditRepository audit;
    private final IdempotencyStore idempotency;
    private final TransactionRunner transactions;
    private final Clock clock;

    /** The caller, their membership and their organization; both rows are locked, except from unlocked(). */
    public record Acting(String actorId, Organization organization, OrganizationMembership caller, Instant now) {

        public boolean administers() {
            return caller.permissionsInEffect(now).contains(OrganizationPermission.ADMINISTER);
        }

        public void requireAdminister() {
            if (!administers()) {
                throw new OrganizationPermissionDeniedException("This needs ADMINISTER in the organization");
            }
        }
    }

    /** The caller as they are now, for a check before a call to another service; run checks again under the lock. */
    public Acting unlocked(String actorId) {
        OrganizationMembership caller = memberships.findByUser(actorId)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + actorId));
        Organization organization = organizations.findById(caller.getOrganizationId()).orElseThrow();
        return new Acting(actorId, organization, caller, OrganizationClock.now(clock));
    }

    /** @return what the action created, also on a replay; null when it creates nothing */
    public String run(String actorId, String operation, UUID key, String fingerprint,
                      Function<Acting, String> action) {
        return once(actorId, operation, key, fingerprint, () -> {
            // a plain id, not the entity: the locked reads below must be the first to load the rows
            String organizationId = memberships.organizationIdOf(actorId)
                    .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + actorId));
            Organization organization = organizations.lockById(organizationId).orElseThrow();
            OrganizationMembership caller = memberships.lockByUser(actorId)
                    .filter(m -> m.getOrganizationId().equals(organizationId))
                    .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + actorId));
            return action.apply(new Acting(actorId, organization, caller, OrganizationClock.now(clock)));
        });
    }

    /** As run, for a caller who may have no organization yet (answering an invitation). */
    public String once(String actorId, String operation, UUID key, String fingerprint,
                       java.util.function.Supplier<String> action) {
        return transactions.inReadCommittedTransaction(() -> {
            users.findByIdForUpdate(new UserId(actorId))
                    .orElseThrow(() -> new NoSuchElementException("User not found: " + actorId));
            IdempotencyStore.Outcome claimed = idempotency.claim(actorId, operation, key, fingerprint);
            if (claimed == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (claimed == IdempotencyStore.Outcome.REPLAY) {
                return idempotency.resultOf(actorId, operation, key).orElse(null);
            }
            String created = action.get();
            if (created != null) {
                idempotency.recordResult(actorId, operation, key, created);
            }
            return created;
        });
    }

    /** The target member, locked; a user of another organization is absent. */
    public OrganizationMembership lockMember(Acting acting, String userId) {
        String organizationId = acting.organization().getOrganizationId();
        return userId.equals(acting.actorId()) ? acting.caller() : memberships.lockByUser(userId)
                .filter(m -> m.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> OrganizationNotFoundException.member(organizationId, userId));
    }

    public void audit(String actorId, Organization organization, String action, String reviewId, String reason,
                      Map<String, Object> details, Instant now) {
        audit.append(new OrganizationAuditEvent(actorId, organization.getTradingRole().name(), action,
                organization.getOrganizationId(), null, reviewId, reason, details, now));
    }
}
