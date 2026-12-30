package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.OrganizationProfileChange;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;

import java.time.Instant;

/**
 * Contract ProfileChangeRequest: the new values and how far the review is. organizationName and taxCode are null, as
 * only the bank account can change (#1141); reason is the OPERATOR's when REJECTED.
 */
public record ProfileChangeResponse(String status, String organizationName, String taxCode, Instant requestedAt,
                                    String reason) {

    public static ProfileChangeResponse of(OrganizationProfileChange change, OrganizationReview review) {
        String status = review.isDecided() ? review.getStage().name() : "PENDING";
        String reason = review.getStage() == OrganizationReviewStage.REJECTED ? review.getProposal().reason() : null;
        return new ProfileChangeResponse(status, null, null, change.requestedAt(), reason);
    }
}
