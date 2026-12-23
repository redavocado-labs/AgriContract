package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationReviewResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.service.OrganizationReviewViews;
import com.agricontract.user.domain.model.OrganizationReview;
import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
import com.agricontract.user.domain.model.vo.OrganizationReviewStage;
import com.agricontract.user.domain.repository.OrganizationReviewRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// listOrganizationReviews: oldest first, filtered by kind and stage. No submission and no documents (Restricted,
// data-governance §4): the full file is opened with getOrganizationReview, which is read-audited.
@Service
@RequiredArgsConstructor
public class ListOrganizationReviewsUseCaseImpl implements ListOrganizationReviewsUseCase {

    private final OrganizationReviewRepository reviews;
    private final OrganizationReviewViews views;

    @Override
    public PageResult<OrganizationReviewResponse> execute(OrganizationReviewKind kind, OrganizationReviewStage stage,
                                                          int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size between 1 and 100");
        }
        UserProfileRepository.PageSlice<OrganizationReview> slice = reviews.page(kind, stage, page, size);
        return new PageResult<>(slice.content().stream().map(views::summary).toList(), page, size,
                slice.totalElements());
    }
}
