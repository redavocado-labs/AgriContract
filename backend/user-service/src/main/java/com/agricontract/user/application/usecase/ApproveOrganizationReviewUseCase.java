package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.OrganizationReviewResponse;

public interface ApproveOrganizationReviewUseCase {
    OrganizationReviewResponse execute(ApproveOrganizationReviewCommand command);
}
