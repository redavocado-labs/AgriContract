package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.PageResult;

import java.util.List;

// Contract OrganizationReviewPage.
public record OrganizationReviewPageResponse(List<OrganizationReviewResponse> content, int page, int size,
                                             long totalElements, int totalPages) {
    public static OrganizationReviewPageResponse from(PageResult<OrganizationReviewResponse> result) {
        int totalPages = (int) ((result.totalElements() + result.size() - 1) / result.size());
        return new OrganizationReviewPageResponse(result.content(), result.page(), result.size(),
                result.totalElements(), totalPages);
    }
}
