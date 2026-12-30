package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ProfileChangeResponse;
import com.agricontract.user.application.dto.RequestProfileChangeCommand;
import com.agricontract.user.application.service.BankAccountHolders;
import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationApplicationConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationProfileChangeRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * requestProfileChange for the bank account (design §10.6c): a member holding ADMINISTER asks, two OPERATORs approve,
 * and the old account stays in use until then. One open change per organization (409). The bank is asked for the
 * holder first; no answer means no request (503).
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
        acting.requireAdminister();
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

    private String legalNameOfOrganizationOf(String userId) {
        return memberships.findByUser(userId).map(OrganizationMembership::getOrganizationId)
                .flatMap(organizations::findById).map(Organization::getLegalName)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
    }
}
