package com.agricontract.user.application.service;

import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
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
 * representative other than the organization's). Document hashes and change frequency are not computed yet.
 */
@Component
@RequiredArgsConstructor
public class OrganizationReviewViews {

    private final OrganizationApplicationRepository applications;
    private final RepresentativeRequestRepository requests;
    private final RepresentativeChangeRepository changes;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationRepository organizations;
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
        OrganizationReviewResponse.Submission submission = null;
        List<String> documentIds = List.of();
        if (withSubmission) {
            documentIds = documentIds(review);
            switch (review.getKind()) {
                case APPLICATION -> submission = application == null ? null
                        : OrganizationReviewResponse.Submission.of(application);
                case REPRESENTATIVE_REQUEST -> submission = requests.findByReview(review.getReviewId())
                        .map(OrganizationReviewResponse.Submission::of).orElse(null);
                case REPRESENTATIVE_CHANGE -> submission = changes.findChangeByReview(review.getReviewId())
                        .map(OrganizationReviewResponse.Submission::of).orElse(null);
                case AUTHORIZATION -> submission = authorizations.findByReview(review.getReviewId())
                        .map(OrganizationReviewResponse.Submission::of).orElse(null);
            }
        }
        // An open application shows the organization of its tax code now: another approval may have created it since
        // the submit, and the approval then performs a join.
        Optional<Organization> organization = review.getKind() == OrganizationReviewKind.APPLICATION
                && !review.isDecided()
                ? organizations.findByTaxCode(review.getTaxCode())
                : Optional.ofNullable(review.getExistingOrganizationId()).flatMap(organizations::findById);
        String existingOrganizationId = organization.map(Organization::getOrganizationId)
                .orElse(review.getExistingOrganizationId());
        String applicantName = review.getApplicantUserId() == null ? null
                : users.findById(new UserId(review.getApplicantUserId())).map(UserProfile::getOrganizationName)
                .orElse(null);
        return OrganizationReviewResponse.of(review, submission, documentIds, existingOrganizationId,
                organization.map(Organization::getLegalName).orElse(null), applicantName,
                signals(review, application, organization.orElse(null)));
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
        };
    }
}
