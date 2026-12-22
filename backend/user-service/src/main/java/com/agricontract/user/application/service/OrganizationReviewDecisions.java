package com.agricontract.user.application.service;

import com.agricontract.user.application.dto.AuthorityNotice;
import com.agricontract.user.application.port.OrganizationNoticePublisher;
import com.agricontract.user.domain.exception.DuplicateMembershipException;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.RepresentativeChange;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationNoticeTokenRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.RepresentativeChangeRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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

    private final OrganizationApplicationRepository applications;
    private final OrganizationRepository organizations;
    private final OrganizationMembershipRepository memberships;
    private final UserProfileRepository users;
    private final OrganizationAuditRepository audit;
    private final RepresentativeChangeRepository changes;
    private final OrganizationNoticeTokenRepository noticeTokens;
    private final OrganizationNoticePublisher notices;

    public void applicationApproved(OrganizationReview review, String checkerId, Instant now) {
        OrganizationApplication application = lockApplication(review);
        Organization organization = organizations.findByTaxCode(application.getTaxCode()).orElse(null);
        String action;
        if (organization == null) {
            String legalName = legalNameOf(application);
            organization = Organization.verified(UUID.randomUUID().toString(), application, legalName,
                    application.getApplicantCapacity() == ApplicantCapacity.LEGAL_REPRESENTATIVE ? legalName : null,
                    now);
            organizations.insert(organization);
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
                organization.representativeJoined(application.getApplicantUserId());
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
            notifyRepresentative(organization, membership, application.getApplicantUserId(), now);
        }
    }

    /**
     * Two OPERATORs approved a change of representative (design §10.5): the previous representative loses the root
     * position; the new one becomes the root member when they have an account in the organization.
     */
    public void representativeChanged(OrganizationReview review, String checkerId, Instant now) {
        RepresentativeChange change = changes.findChangeByReview(review.getReviewId())
                .orElseThrow(() -> new IllegalStateException("No change for review " + review.getReviewId()));
        Organization organization = organizations.findById(change.organizationId()).orElseThrow();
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

    // "Nam vừa được cấp quyền ký thay công ty" (design §10.5): the legal representative hears of every authorization,
    // with or without an account, and gets the single-use revoke link.
    private void notifyRepresentative(Organization organization, OrganizationMembership member, String memberUserId,
                                      Instant now) {
        Optional<String> email = Optional.ofNullable(organization.getLegalRepresentativeUserId())
                .flatMap(id -> users.findById(new UserId(id))).map(UserProfile::verifiedContactEmail)
                .or(() -> Optional.ofNullable(organization.getLegalRepresentativeContact()));
        if (email.isEmpty()) {
            log.warn("event=authority_notice_skipped organizationId={} member={} reason=no_representative_email",
                    organization.getOrganizationId(), memberUserId);
            return;
        }
        String token = NoticeTokens.newToken();
        noticeTokens.insert(NoticeTokens.hash(token), organization.getOrganizationId(), memberUserId, now);
        String memberName = users.findById(new UserId(memberUserId)).map(UserProfile::getOrganizationName)
                .orElse(null);
        notices.authorityNotice(new AuthorityNotice(organization.getOrganizationId(), organization.getLegalName(),
                "AUTHORITY_GRANTED", "LEGAL_REPRESENTATIVE", email.get(), memberName,
                member.getPermissions().stream().sorted().map(Enum::name).toList(),
                member.getAuthorizationExpiresAt(), token, now));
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

    // The tax registry name comes with the Casso lookup (#842). Until then the organization is named after the name
    // the applicant registered with (UserProfile.organizationName, which D132 replaces), else its tax code.
    private String legalNameOf(OrganizationApplication application) {
        return users.findById(new UserId(application.getApplicantUserId()))
                .map(UserProfile::getOrganizationName)
                .filter(name -> name != null && !name.isBlank())
                .orElse(application.getTaxCode());
    }
}
