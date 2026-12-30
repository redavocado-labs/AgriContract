package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;
import com.agricontract.user.application.dto.SubmitOrganizationAuthorizationCommand;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationDocuments;
import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * submitOrganizationAuthorization (design §10.4): a letter giving a member SIGN and/or ADMINISTER goes to two OPERATORs.
 * Sent by a member holding ADMINISTER, or by the member it is for: it grants nothing until approved. The document is the
 * sender's own scanned AUTHORIZATION_LETTER; the end date is after today and at most 12 months ahead. One letter per
 * member in review (409).
 */
@Service
@RequiredArgsConstructor
public class SubmitOrganizationAuthorizationUseCaseImpl implements SubmitOrganizationAuthorizationUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationReviewRepository reviews;
    private final KycDocumentRepository documents;
    private final Clock clock;

    @Override
    public OrganizationAuthorizationResponse execute(SubmitOrganizationAuthorizationCommand c) {
        String fingerprint = RequestFingerprint.of(c.memberUserId(),
                c.permissions().stream().sorted().toList().toString(), c.documentId(),
                Objects.toString(c.letterNumber()), c.expiresOn().toString());
        String id = actions.run(c.actorId(), "SUBMIT_ORGANIZATION_AUTHORIZATION", c.idempotencyKey(), fingerprint,
                a -> submit(c, a));
        return OrganizationAuthorizationResponse.of(authorizations.findById(id).orElseThrow(),
                OrganizationClock.now(clock));
    }

    private String submit(SubmitOrganizationAuthorizationCommand c, OrganizationMemberActions.Acting a) {
        if (!c.memberUserId().equals(c.actorId())) {
            a.requireAdminister();
        }
        LocalDate today = OrganizationClock.today(clock);
        if (!c.expiresOn().isAfter(today)
                || c.expiresOn().isAfter(today.plusMonths(OrganizationApplication.MAX_AUTHORIZATION_MONTHS))) {
            throw new IllegalArgumentException("expiresOn must be after today and at most "
                    + OrganizationApplication.MAX_AUTHORIZATION_MONTHS + " months ahead");
        }
        OrganizationMembership member = actions.lockMember(a, c.memberUserId());
        if (member.isLegalRepresentative()) {
            throw conflict("The legal representative needs no letter");
        }
        if (member.isSuspended()) {
            throw conflict("The member is suspended");
        }
        if (!a.organization().isVerified()) {
            throw conflict("The organization is " + a.organization().getStatus());
        }
        String organizationId = a.organization().getOrganizationId();
        if (authorizations.existsInReview(organizationId, c.memberUserId())) {
            throw conflict("A letter for this member is already in review");
        }
        List<String> letter = List.of(c.documentId());
        OrganizationDocuments.requireReady(documents, c.actorId(), letter);
        if (!OrganizationDocuments.anyOfType(documents, c.actorId(), letter, KycDocumentType.AUTHORIZATION_LETTER)) {
            throw new IllegalArgumentException("documentId must be an AUTHORIZATION_LETTER");
        }
        OrganizationReview review = OrganizationReview.ofAuthorization(UUID.randomUUID().toString(),
                a.organization().getTaxCode(), organizationId, c.actorId(), a.now());
        OrganizationAuthorization authorization = OrganizationAuthorization.submit(UUID.randomUUID().toString(),
                organizationId, c.memberUserId(), review.getReviewId(), c.documentId(), c.letterNumber(),
                c.permissions(), OrganizationClock.endOf(c.expiresOn()), c.actorId(), a.now());
        reviews.insert(review);
        authorizations.save(authorization);
        actions.audit(c.actorId(), a.organization(), "AUTHORIZATION_SUBMITTED", review.getReviewId(), null,
                Map.of("authorizationId", authorization.getAuthorizationId(), "memberUserId", c.memberUserId(),
                        "permissions", c.permissions().stream().sorted().map(Enum::name).toList(), "expiresAt",
                        authorization.getExpiresAt().toString(), "documentId", c.documentId()), a.now());
        return authorization.getAuthorizationId();
    }

    private static OrganizationMembershipConflictException conflict(String message) {
        return new OrganizationMembershipConflictException(OrganizationMembershipConflictException.AUTHORIZATION,
                message);
    }
}
