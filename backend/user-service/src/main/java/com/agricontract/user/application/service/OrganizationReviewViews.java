package com.agricontract.user.application.service;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationApplication;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationApplicationRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the OPERATOR's view of a review: the application as submitted, the existing organization's name and the
 * anomaly signals this service can see (design §10.7). Only SHARED_TAX_CODE_ACCOUNTS is computed so far: other
 * accounts applied for the same tax code. The other signals need document hashes, the representative on the
 * registration and contact reuse, which no source gives yet.
 */
@Component
@RequiredArgsConstructor
public class OrganizationReviewViews {

    private final OrganizationApplicationRepository applications;
    private final OrganizationRepository organizations;
    private final UserProfileRepository users;

    public OrganizationReviewResponse view(OrganizationReview review) {
        OrganizationApplication application = review.getApplicationId() == null ? null
                : applications.findById(review.getApplicationId()).orElse(null);
        String organizationName = review.getExistingOrganizationId() == null ? null
                : organizations.findById(review.getExistingOrganizationId()).map(Organization::getLegalName)
                .orElse(null);
        String applicantName = review.getApplicantUserId() == null ? null
                : users.findById(new UserId(review.getApplicantUserId())).map(UserProfile::getOrganizationName)
                .orElse(null);
        List<String> signals = new ArrayList<>();
        if (review.getApplicantUserId() != null
                && applications.existsByTaxCodeFromAnotherApplicant(review.getTaxCode(), review.getApplicantUserId())) {
            signals.add("SHARED_TAX_CODE_ACCOUNTS");
        }
        return OrganizationReviewResponse.of(review, application, organizationName, applicantName, signals);
    }
}
