package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.ProposeOrganizationReviewCommand;

public interface ProposeOrganizationReviewDecisionUseCase {
    OrganizationReviewResponse execute(ProposeOrganizationReviewCommand command);
}
