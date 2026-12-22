package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;

public interface ListOrganizationReviewsUseCase {
    PageResult<OrganizationReviewResponse> execute(OrganizationReviewKind kind, OrganizationReviewStage stage,
                                                   int page, int size);
}
