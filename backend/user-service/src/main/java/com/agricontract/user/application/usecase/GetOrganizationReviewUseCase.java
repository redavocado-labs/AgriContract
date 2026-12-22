package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationReviewResponse;

public interface GetOrganizationReviewUseCase {
    OrganizationReviewResponse execute(String actorId, String actorRole, String reviewId);
}
