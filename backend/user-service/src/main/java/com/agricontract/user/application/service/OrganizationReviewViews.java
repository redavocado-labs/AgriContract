package com.agricontract.user.application.service;

import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.domain.model.AccountHolder;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationProfileChangeRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.RepresentativeChangeRepository;
import com.agricontract.user.domain.repository.RepresentativeRequestRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Builds the OPERATOR's view of a review: what was submitted (application, public representative request or change
 * of representative), its documents, the organization as it is now and the anomaly signals this service can see
 * (design §10.7): SHARED_TAX_CODE_ACCOUNTS (other accounts applied for the same tax code), SHARED_CONTACT (the
 * declared representative email was declared under another tax code) and REPRESENTATIVE_MISMATCH (a join naming a
 * representative other than the organization's). Document hashes and change frequency are not computed yet. A bank
 * account holder who is not the organization (D142) shows as submission.accountHolderMatchesLegalName = false: the
 * contract's anomalySignals have no value for it.
 */
@Component
@RequiredArgsConstructor
public class OrganizationReviewViews {

    private final OrganizationApplicationRepository applications;
    private final RepresentativeRequestRepository requests;
    private final RepresentativeChangeRepository changes;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationProfileChangeRepository profileChanges;
    private final OrganizationRepository organizations;
    private final LegalNames legalNames;
    private final UserProfileRepository users;

    /** getOrganizationReview, read-audited by the caller: the submission and its documents. */
    public OrganizationReviewResponse view(OrganizationReview review) {
        return build(review, true);
    }

    /**
     * listOrganizationReviews, not read-audited: no submission and no documents, which are Restricted
     * (data-governance §4); the OPERATOR opens the review to see them.
     */
    public OrganizationReviewResponse summary(OrganizationReview review) {
        return build(review, false);
    }

    private OrganizationReviewResponse build(OrganizationReview review, boolean withSubmission) {
        OrganizationApplication application = review.getKind() == OrganizationReviewKind.APPLICATION
                ? applications.findById(review.getApplicationId()).orElse(null) : null;
        // An open application shows the organization of its tax code now: another approval may have created it since
        // the submit, and the approval then performs a join.
        Optional<Organization> organization = review.getKind() == OrganizationReviewKind.APPLICATION
                && !review.isDecided()
                ? organizations.findByTaxCode(review.getTaxCode())
                : Optional.ofNullable(review.getExistingOrganizationId()).flatMap(organizations::findById);
        OrganizationReviewResponse.Submission submission = null;
        List<String> documentIds = List.of();
        if (withSubmission) {
            documentIds = documentIds(review);
            switch (review.getKind()) {
                case APPLICATION -> submission = application == null ? null
                        : OrganizationReviewResponse.Submission.of(application,
                        holderMatches(application, organization.orElse(null)));
                case PROFILE_CHANGE -> submission = profileChanges.findProfileChangeByReview(review.getReviewId())
                        .map(c -> OrganizationReviewResponse.Submission.of(c, organization
                                .map(o -> holderMatches(c, o)).orElse(null))).orElse(null);
                case REPRESENTATIVE_REQUEST -> submission = requests.findByReview(review.getReviewId())
                        .map(OrganizationReviewResponse.Submission::of).orElse(null);
                case REPRESENTATIVE_CHANGE -> submission = changes.findChangeByReview(review.getReviewId())
                        .map(OrganizationReviewResponse.Submission::of).orElse(null);
                case AUTHORIZATION -> submission = authorizations.findByReview(review.getReviewId())
                        .map(OrganizationReviewResponse.Submission::of).orElse(null);
            }
        }
        String existingOrganizationId = organization.map(Organization::getOrganizationId)
                .orElse(review.getExistingOrganizationId());
        String applicantName = review.getApplicantUserId() == null ? null
                : users.findById(new UserId(review.getApplicantUserId())).map(UserProfile::displayName)
                .orElse(null);
        return OrganizationReviewResponse.of(review, submission, documentIds, existingOrganizationId,
                organization.map(Organization::getLegalName).orElse(null), applicantName,
                signals(review, application, organization.orElse(null)));
    }

    // Against the organization the application joins, else the name its organization would get.
    private Boolean holderMatches(OrganizationApplication a, Organization organization) {
        if (organization != null) {
            return AccountHolder.matches(a.getBankAccountHolderName(), organization.getType(),
                    organization.getLegalName(), organization.getLegalRepresentativeName());
        }
        String owner = a.getLegalRepresentativeName();
        if (owner == null && a.getApplicantCapacity() == ApplicantCapacity.LEGAL_REPRESENTATIVE) {
            owner = users.findById(new UserId(a.getApplicantUserId())).map(UserProfile::displayName).orElse(null);
        }
        return AccountHolder.matches(a.getBankAccountHolderName(), a.getOrganizationType(),
                legalNames.declaredBy(a.getApplicantUserId()).orElse(null), owner);
    }

    private static Boolean holderMatches(OrganizationProfileChange c, Organization o) {
        return AccountHolder.matches(c.bankAccountHolderName(), o.getType(), o.getLegalName(),
                o.getLegalRepresentativeName());
    }

    private List<String> signals(OrganizationReview review, OrganizationApplication application,
                                 Organization organization) {
        List<String> signals = new ArrayList<>();
        if (application == null) {
            return signals;
        }
        if (applications.existsByTaxCodeFromAnotherApplicant(review.getTaxCode(), review.getApplicantUserId())) {
            signals.add("SHARED_TAX_CODE_ACCOUNTS");
        }
        String contact = application.getLegalRepresentativeContact();
        if (contact != null && applications.existsByContactUnderAnotherTaxCode(contact, review.getTaxCode())) {
            signals.add("SHARED_CONTACT");
        }
        if (organization != null && application.getLegalRepresentativeName() != null
                && organization.getLegalRepresentativeName() != null
                && !normalized(application.getLegalRepresentativeName())
                .equals(normalized(organization.getLegalRepresentativeName()))) {
            signals.add("REPRESENTATIVE_MISMATCH");
        }
        return signals;
    }

    // Case and extra spaces ignored.
    private static String normalized(String name) {
        return name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** The files listed on this review, which are the only ones downloadOrganizationReviewDocument opens. */
    public List<String> documentIds(OrganizationReview review) {
        return switch (review.getKind()) {
            case APPLICATION -> applications.findById(review.getApplicationId())
                    .map(a -> a.getDocumentIds()).orElse(List.of());
            case REPRESENTATIVE_REQUEST -> requests.findByReview(review.getReviewId())
                    .map(r -> r.documentIds()).orElse(List.of());
            case REPRESENTATIVE_CHANGE -> changes.findChangeByReview(review.getReviewId())
                    .map(c -> c.documentIds()).orElse(List.of());
            case AUTHORIZATION -> authorizations.findByReview(review.getReviewId())
                    .map(a -> List.of(a.getDocumentId())).orElse(List.of());
            // the account is checked with the bank; the contract asks for no document
            case PROFILE_CHANGE -> List.of();
        };
    }
}
