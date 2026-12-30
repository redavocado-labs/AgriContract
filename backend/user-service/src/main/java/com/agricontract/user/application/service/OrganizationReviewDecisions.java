package com.agricontract.user.application.service;

import com.agricontract.user.application.port.OrganizationBankAccountPublisher;
import com.agricontract.user.domain.exception.DuplicateMembershipException;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.RepresentativeChange;
import com.agricontract.user.domain.model.RepresentativeRequest;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationProfileChangeRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.RepresentativeChangeRepository;
import com.agricontract.user.domain.repository.RepresentativeRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What a decided APPLICATION review does, inside the decision's transaction (design §10.6).
 * <ul>
 *   <li>Approved, tax code without an organization: the organization is written VERIFIED and the applicant becomes
 *   its first member: the root member if they are the legal representative, else with the letter's permissions until
 *   its end date.</li>
 *   <li>Approved, tax code with an organization: a join. The trading role must be the organization's, and only one
 *   account can be the legal representative.</li>
 *   <li>Rejected (by the maker): the applicant sees REJECTED with the reason.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationReviewDecisions {

    // PartySnapshot.address
    private static final int MAX_ADDRESS_LENGTH = 500;

    private final OrganizationApplicationRepository applications;
    private final OrganizationRepository organizations;
    private final OrganizationMembershipRepository memberships;
    private final UserProfileRepository users;
    private final OrganizationAuditRepository audit;
    private final RepresentativeChangeRepository changes;
    private final RepresentativeRequestRepository requests;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationNotices notices;
    private final OrganizationProfileChangeRepository profileChanges;
    private final OrganizationBankAccountPublisher bankAccounts;
    private final LegalNames legalNames;

    public void applicationApproved(OrganizationReview review, String checkerId, Instant now) {
        OrganizationApplication application = lockApplication(review);
        if (application.getApplicantCapacity() == ApplicantCapacity.AUTHORIZED_PERSON
                && now.isAfter(OrganizationClock.endOf(application.getAuthorizationExpiresOn()))) {
            throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                    "The authorization letter ended on " + application.getAuthorizationExpiresOn()
                            + "; reject this application");
        }
        Organization organization = organizations.lockByTaxCode(application.getTaxCode()).orElse(null);
        String action;
        if (organization == null) {
            organization = Organization.verified(UUID.randomUUID().toString(), application,
                    legalNameOf(application), addressOf(application), now);
            organizations.insert(organization);
            bankAccountSet(organization, now);
            action = "ORGANIZATION_VERIFIED";
        } else {
            if (organization.getTradingRole() != application.getTradingRole()) {
                throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                        "The organization trades as " + organization.getTradingRole() + "; reject this application");
            }
            if (application.getApplicantCapacity() == ApplicantCapacity.LEGAL_REPRESENTATIVE) {
                if (organization.getLegalRepresentativeUserId() != null) {
                    throw new OrganizationReviewConflictException(
                            OrganizationReviewConflictException.STATE_CONFLICT,
                            "The organization's legal representative already has an account; reject this application"
                                    + " or review a change of representative");
                }
                organization.representativeJoined(application.getApplicantUserId(),
                        application.getLegalRepresentativeName());
                organizations.update(organization);
            }
            action = "MEMBER_JOINED";
        }
        review.existingOrganization(organization.getOrganizationId());
        OrganizationMembership membership = application.getApplicantCapacity()
                == ApplicantCapacity.LEGAL_REPRESENTATIVE
                ? OrganizationMembership.legalRepresentative(organization.getOrganizationId(),
                application.getApplicantUserId(), now)
                : OrganizationMembership.authorized(organization.getOrganizationId(),
                application.getApplicantUserId(), application.getRequestedPermissions(),
                OrganizationClock.endOf(application.getAuthorizationExpiresOn()), now);
        try {
            memberships.insert(membership);
        } catch (DuplicateMembershipException e) {
            throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                    "The applicant joined another organization meanwhile; reject this application");
        }
        application.approved(now);
        applications.update(application);
        audit.append(new OrganizationAuditEvent(checkerId, "OPERATOR", action, organization.getOrganizationId(),
                application.getApplicationId(), review.getReviewId(), review.getOverrideReason(),
                Map.of("memberUserId", application.getApplicantUserId(),
                        "legalRepresentative", membership.isLegalRepresentative(),
                        "permissions", membership.getPermissions().stream().sorted().map(Enum::name).toList()),
                now));
        if (!membership.isLegalRepresentative()) {
            Set<OrganizationPermission> byLetter = membership.getPermissions();
            byLetter.remove(OrganizationPermission.TRADE);
            if (!byLetter.isEmpty()) {
                authorizations.save(OrganizationAuthorization.ofApplication(UUID.randomUUID().toString(),
                        organization.getOrganizationId(), application.getApplicantUserId(), byLetter,
                        membership.getAuthorizationExpiresAt(), now));
            }
            notices.granted(organization, application.getApplicantUserId(), membership.getPermissions(),
                    membership.getAuthorizationExpiresAt(), now);
        }
    }

    /**
     * Two OPERATORs approved a change of representative (design §10.5): the previous representative loses the root
     * position; the new one becomes the root member when they have an account in the organization.
     */
    public void representativeChanged(OrganizationReview review, String checkerId, Instant now) {
        RepresentativeChange change = changes.findChangeByReview(review.getReviewId())
                .orElseThrow(() -> new IllegalStateException("No change for review " + review.getReviewId()));
        Organization organization = organizations.lockById(change.organizationId()).orElseThrow();
        endSuspensionsOf(review, checkerId, now);
        String previous = organization.getLegalRepresentativeUserId();
        if (previous != null && !previous.equals(change.newRepresentativeUserId())) {
            memberships.lockByUser(previous).ifPresent(old -> {
                old.loseLegalRepresentative();
                memberships.update(old);
            });
        }
        if (change.newRepresentativeUserId() != null) {
            OrganizationMembership next = memberships.lockByUser(change.newRepresentativeUserId())
                    .filter(m -> m.getOrganizationId().equals(organization.getOrganizationId()))
                    .orElseThrow(() -> new OrganizationReviewConflictException(
                            OrganizationReviewConflictException.STATE_CONFLICT,
                            "The new representative is no longer a member of the organization; reject this change"));
            if (next.isSuspended()) {
                throw new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                        "The new representative is suspended; reject this change");
            }
            next.becomeLegalRepresentative();
            memberships.update(next);
        }
        organization.representativeChanged(change.newRepresentativeName(),
                change.newRepresentativeUserId() == null ? change.newRepresentativeContact() : null,
                change.newRepresentativeUserId());
        organizations.update(organization);
        Map<String, Object> details = new HashMap<>();
        details.put("previousRepresentativeUserId", previous);
        details.put("newRepresentativeUserId", change.newRepresentativeUserId());
        details.put("newRepresentativeName", change.newRepresentativeName());
        audit.append(new OrganizationAuditEvent(checkerId, "OPERATOR", "REPRESENTATIVE_CHANGED",
                organization.getOrganizationId(), null, review.getReviewId(), review.getOverrideReason(), details,
                now));
    }

    /**
     * Two OPERATORs approved another bank account (design §10.6c, requestProfileChange): it replaces the stored one
     * and bank-service is told. Money already in escrow is not moved.
     */
    public void profileChanged(OrganizationReview review, String checkerId, Instant now) {
        OrganizationProfileChange change = profileChanges.findProfileChangeByReview(review.getReviewId())
                .orElseThrow(() -> new IllegalStateException("No profile change for review " + review.getReviewId()));
        Organization organization = organizations.lockById(change.organizationId()).orElseThrow();
        Map<String, Object> details = new HashMap<>();
        details.put("previousBankCode", organization.getBankCode());
        details.put("previousBankAccount", organization.maskedBankAccount());
        organization.bankAccountChanged(change.bankCode(), change.bankAccountNumber(),
                change.bankAccountHolderName());
        organizations.update(organization);
        details.put("bankCode", organization.getBankCode());
        details.put("bankAccount", organization.maskedBankAccount());
        details.put("accountHolderName", organization.getBankAccountHolderName());
        audit.append(new OrganizationAuditEvent(checkerId, "OPERATOR", "BANK_ACCOUNT_CHANGED",
                organization.getOrganizationId(), null, review.getReviewId(), review.getOverrideReason(), details,
                now));
        bankAccountSet(organization, now);
    }

    // The event needs the holder name. An application submitted before the bank lookup existed (#884) has none: the
    // organization declares its account again with requestProfileChange.
    private void bankAccountSet(Organization organization, Instant now) {
        if (organization.getBankAccountHolderName() == null) {
            log.warn("event=organization_bank_account_not_published organizationId={} reason=no_holder_name",
                    organization.getOrganizationId());
            return;
        }
        bankAccounts.bankAccountSet(organization, now);
    }

    /** The maker rejected a change of representative: the suspensions made while it waited end (design §10.5). */
    public void representativeChangeRejected(OrganizationReview review, String operatorId, Instant now) {
        organizations.lockById(review.getExistingOrganizationId());
        endSuspensionsOf(review, operatorId, now);
    }

    /**
     * One OPERATOR verified a representative request (design §10.5, proposeOrganizationReviewDecision): a request
     * that came from a notice link names the member, who is suspended at once. Without one, the OPERATOR identifies
     * the member and calls suspendOrganizationMemberEmergency. A tax code without an organization has no member to
     * act on: 409.
     */
    public void representativeRequestVerified(OrganizationReview review, String operatorId, Instant now) {
        RepresentativeRequest request = requests.findByReview(review.getReviewId())
                .orElseThrow(() -> new IllegalStateException("No request for review " + review.getReviewId()));
        Organization organization = organizations.lockByTaxCode(review.getTaxCode())
                .orElseThrow(() -> new OrganizationReviewConflictException(
                        OrganizationReviewConflictException.STATE_CONFLICT,
                        "No organization has this tax code; reject the request"));
        review.existingOrganization(organization.getOrganizationId());
        if (request.memberUserId() == null) {
            return;
        }
        Optional<OrganizationMembership> member = memberships.lockByUser(request.memberUserId())
                .filter(m -> m.getOrganizationId().equals(organization.getOrganizationId()));
        if (member.isEmpty()) {
            log.warn("event=representative_request_member_gone reviewId={} member={}", review.getReviewId(),
                    request.memberUserId());
            return;
        }
        String reason = Optional.ofNullable(review.getProposal().reason()).filter(r -> !r.isBlank())
                .orElse("Representative request " + request.type().name());
        if (member.get().suspend(reason, review.getReviewId(), review.getKind(), now)) {
            memberships.update(member.get());
            audit.append(new OrganizationAuditEvent(operatorId, "OPERATOR", "MEMBER_SUSPENDED_EMERGENCY",
                    organization.getOrganizationId(), null, review.getReviewId(), reason,
                    Map.of("memberUserId", request.memberUserId(), "reviewKind", review.getKind().name()), now));
        }
    }

    private void endSuspensionsOf(OrganizationReview review, String actorId, Instant now) {
        for (OrganizationMembership member : memberships.lockSuspendedByReview(review.getReviewId())) {
            member.endSuspension();
            memberships.update(member);
            audit.append(new OrganizationAuditEvent(actorId, "OPERATOR", "MEMBER_SUSPENSION_ENDED",
                    member.getOrganizationId(), null, review.getReviewId(), null,
                    Map.of("memberUserId", member.getUserId(), "reviewStage", review.getStage().name()), now));
        }
    }

    /**
     * Two OPERATORs approved a letter for a member (design §10.4): SIGN and/or ADMINISTER until its end. The member may
     * have left, been suspended or become the legal representative while it was in review: 409, reject it.
     */
    public void authorizationApproved(OrganizationReview review, String checkerId, Instant now) {
        Organization organization = organizations.lockById(review.getExistingOrganizationId()).orElseThrow();
        OrganizationAuthorization letter = letterOf(review);
        if (now.isAfter(letter.getExpiresAt())) {
            throw letterConflict("The authorization letter has ended");
        }
        OrganizationMembership member = memberships.lockByUser(letter.getMemberUserId())
                .filter(m -> m.getOrganizationId().equals(organization.getOrganizationId()))
                .orElseThrow(() -> letterConflict("The person is no longer a member of the organization"));
        if (member.isSuspended()) {
            throw letterConflict("The member is suspended");
        }
        if (member.isLegalRepresentative()) {
            throw letterConflict("The member is now the legal representative");
        }
        letter.approved();
        authorizations.save(letter);
        member.grantByLetter(letter.getPermissions(), letter.getExpiresAt());
        memberships.update(member);
        audit.append(new OrganizationAuditEvent(checkerId, "OPERATOR", "AUTHORIZATION_GRANTED",
                organization.getOrganizationId(), null, review.getReviewId(), review.getOverrideReason(),
                Map.of("authorizationId", letter.getAuthorizationId(), "memberUserId", letter.getMemberUserId(),
                        "permissions", letter.getPermissions().stream().sorted().map(Enum::name).toList(),
                        "expiresAt", letter.getExpiresAt().toString()), now));
        notices.granted(organization, letter.getMemberUserId(), letter.getPermissions(), letter.getExpiresAt(), now);
    }

    /** The maker rejected the letter; the reason is on the review. */
    public void authorizationRejected(OrganizationReview review) {
        organizations.lockById(review.getExistingOrganizationId());
        OrganizationAuthorization letter = letterOf(review);
        letter.rejected();
        authorizations.save(letter);
    }

    private OrganizationAuthorization letterOf(OrganizationReview review) {
        return authorizations.findByReview(review.getReviewId())
                .orElseThrow(() -> new IllegalStateException("No letter for review " + review.getReviewId()));
    }

    private static OrganizationReviewConflictException letterConflict(String what) {
        return new OrganizationReviewConflictException(OrganizationReviewConflictException.STATE_CONFLICT,
                what + "; reject this letter");
    }

    public void documentsRequested(OrganizationReview review) {
        OrganizationApplication application = lockApplication(review);
        application.documentsRequested(review.getProposal().requestedDocuments());
        applications.update(application);
    }

    public void applicationRejected(OrganizationReview review, Instant now) {
        if (review.getApplicationId() == null) {
            return;
        }
        OrganizationApplication application = lockApplication(review);
        application.rejected(review.getProposal().reason(), now);
        applications.update(application);
    }

    private OrganizationApplication lockApplication(OrganizationReview review) {
        OrganizationApplication application = applications.lockById(review.getApplicationId())
                .orElseThrow(() -> new IllegalStateException("No application for review " + review.getReviewId()));
        if (!application.getStatus().isOpen()) {
            throw new OrganizationApplicationConflictException("The application is already " + application.getStatus());
        }
        return application;
    }

    private String legalNameOf(OrganizationApplication application) {
        return legalNames.declaredBy(application.getApplicantUserId()).orElse(application.getTaxCode());
    }

    // As legalNameOf: the registered address comes with the Casso lookup (#842). Until then it is the address the
    // applicant's profile has at the approval, which the OPERATOR sees on the KYC profile; null when they gave none.
    // A copy: later edits of the profile do not change the organization.
    private String addressOf(OrganizationApplication application) {
        return users.findById(new UserId(application.getApplicantUserId()))
                .map(profile -> profile.getContactInfo().address())
                .filter(address -> !address.isBlank())
                .map(String::trim)
                .map(address -> address.substring(0, Math.min(address.length(), MAX_ADDRESS_LENGTH)))
                .orElse(null);
    }
}
