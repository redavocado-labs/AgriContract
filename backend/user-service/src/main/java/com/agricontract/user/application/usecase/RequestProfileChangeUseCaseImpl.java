package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ProfileChangeResponse;
import com.agricontract.user.application.dto.RequestProfileChangeCommand;
import com.agricontract.user.application.service.BankAccountHolders;
import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.AuthorizationStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationProfileChangeRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * requestProfileChange for the bank account (design §10.6c): two OPERATORs approve, and the old account stays in use
 * until then. The legal representative asks; ADMINISTER is not enough (D177). While the representative has no account,
 * the member who registered the organization asks, as long as their authorization is valid. One open change per
 * organization (409). The bank is asked for the holder first; no answer means no request (503).
 */
@Service
@RequiredArgsConstructor
public class RequestProfileChangeUseCaseImpl implements RequestProfileChangeUseCase {

    static final String OPERATION = "REQUEST_PROFILE_CHANGE";

    private final OrganizationMemberActions actions;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final OrganizationReviewRepository reviews;
    private final OrganizationProfileChangeRepository changes;
    private final OrganizationApplicationRepository applications;
    private final OrganizationAuthorizationRepository authorizations;
    private final BankAccountHolders bankAccountHolders;

    @Override
    public ProfileChangeResponse execute(RequestProfileChangeCommand c) {
        String fingerprint = RequestFingerprint.of(c.bankCode(), c.accountNumber());
        String holderName = bankAccountHolders.forCommand(c.actorId(), OPERATION, c.idempotencyKey(), fingerprint,
                c.bankCode(), c.accountNumber(), () -> legalNameOfOrganizationOf(c.actorId()));
        String changeId = actions.run(c.actorId(), OPERATION, c.idempotencyKey(), fingerprint,
                acting -> request(acting, c, holderName));
        OrganizationProfileChange change = changes.findProfileChange(changeId).orElseThrow();
        return ProfileChangeResponse.of(change, reviews.findById(change.reviewId()).orElseThrow());
    }

    private String request(OrganizationMemberActions.Acting acting, RequestProfileChangeCommand c,
                           String holderName) {
        requireMayChangeBankAccount(acting);
        Organization organization = acting.organization();
        if (reviews.existsOpen(OrganizationReviewKind.PROFILE_CHANGE, organization.getOrganizationId())) {
            throw new OrganizationApplicationConflictException("A profile change of this organization is already in"
                    + " review");
        }
        OrganizationReview review = OrganizationReview.ofProfileChange(UUID.randomUUID().toString(),
                organization.getTaxCode(), organization.getOrganizationId(), c.actorId(), acting.now());
        reviews.insert(review);
        OrganizationProfileChange change = new OrganizationProfileChange(UUID.randomUUID().toString(),
                review.getReviewId(), organization.getOrganizationId(), c.actorId(), c.bankCode(),
                c.accountNumber(), holderName, acting.now());
        changes.insert(change);
        actions.audit(c.actorId(), organization, "PROFILE_CHANGE_REQUESTED", review.getReviewId(), null,
                Map.of("bankCode", change.bankCode(), "bankAccount", change.maskedBankAccount(),
                        "accountHolderName", change.bankAccountHolderName()), acting.now());
        return change.changeId();
    }

    private void requireMayChangeBankAccount(OrganizationMemberActions.Acting acting) {
        String representative = acting.organization().getLegalRepresentativeUserId();
        boolean allowed = !acting.caller().isSuspended()
                && (representative == null ? isAuthorizedRegistrant(acting) : representative.equals(acting.actorId()));
        if (!allowed) {
            throw new OrganizationPermissionDeniedException("Only the legal representative may change the bank account,"
                    + " or the member who registered the organization while the representative has no account");
        }
    }

    // The authorization is a letter still in effect. A registration letter for TRADE alone is not stored as one (TRADE
    // needs no letter): its end is on the membership.
    private boolean isAuthorizedRegistrant(OrganizationMemberActions.Acting acting) {
        String organizationId = acting.organization().getOrganizationId();
        OrganizationApplication opening = applications.findOpening(organizationId)
                .filter(a -> a.getApplicantUserId().equals(acting.actorId())).orElse(null);
        if (opening == null) {
            return false;
        }
        if (authorizations.findActiveByMember(organizationId, acting.actorId()).stream()
                .anyMatch(letter -> letter.statusAt(acting.now()) == AuthorizationStatus.ACTIVE)) {
            return true;
        }
        Instant end = acting.caller().getAuthorizationExpiresAt();
        return opening.getRequestedPermissions().equals(Set.of(OrganizationPermission.TRADE))
                && end != null && !acting.now().isAfter(end);
    }

    private String legalNameOfOrganizationOf(String userId) {
        return memberships.findByUser(userId).map(OrganizationMembership::getOrganizationId)
                .flatMap(organizations::findById).map(Organization::getLegalName)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
    }
}
