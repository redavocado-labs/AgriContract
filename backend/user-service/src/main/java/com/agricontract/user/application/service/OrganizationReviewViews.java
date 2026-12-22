package com.agricontract.user.application.service;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.UserProfile;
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

/**
 * Builds the OPERATOR's view of a review: what was submitted (application, public representative request or change
 * of representative), its documents, the organization's name and the anomaly signals this service can see (design
 * §10.7). Only SHARED_TAX_CODE_ACCOUNTS is computed so far: other accounts applied for the same tax code. The other
 * signals need document hashes, the representative on the registration and contact reuse, which no source gives yet.
 */
@Component
@RequiredArgsConstructor
public class OrganizationReviewViews {

    private final OrganizationApplicationRepository applications;
    private final RepresentativeRequestRepository requests;
    private final RepresentativeChangeRepository changes;
    private final OrganizationRepository organizations;
    private final UserProfileRepository users;

    public OrganizationReviewResponse view(OrganizationReview review) {
        OrganizationReviewResponse.Submission submission = null;
        List<String> documentIds = documentIds(review);
        switch (review.getKind()) {
            case APPLICATION -> submission = applications.findById(review.getApplicationId())
                    .map(OrganizationReviewResponse.Submission::of).orElse(null);
            case REPRESENTATIVE_REQUEST -> submission = requests.findByReview(review.getReviewId())
                    .map(OrganizationReviewResponse.Submission::of).orElse(null);
            case REPRESENTATIVE_CHANGE -> submission = changes.findChangeByReview(review.getReviewId())
                    .map(OrganizationReviewResponse.Submission::of).orElse(null);
            default -> { }
        }
        String organizationName = review.getExistingOrganizationId() == null ? null
                : organizations.findById(review.getExistingOrganizationId()).map(Organization::getLegalName)
                .orElse(null);
        String applicantName = review.getApplicantUserId() == null ? null
                : users.findById(new UserId(review.getApplicantUserId())).map(UserProfile::getOrganizationName)
                .orElse(null);
        List<String> signals = new ArrayList<>();
        if (review.getApplicationId() != null
                && applications.existsByTaxCodeFromAnotherApplicant(review.getTaxCode(), review.getApplicantUserId())) {
            signals.add("SHARED_TAX_CODE_ACCOUNTS");
        }
        return OrganizationReviewResponse.of(review, submission, documentIds, organizationName, applicantName,
                signals);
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
            default -> List.of();
        };
    }
}
