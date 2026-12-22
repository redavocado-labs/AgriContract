package com.agricontract.user.domain.model.vo;

// OrganizationReview.stage: the maker proposes in WAITING_MAKER or ENHANCED_REVIEW, the checker decides in
// WAITING_CHECKER.
public enum OrganizationReviewStage {
    WAITING_MAKER,
    WAITING_CHECKER,
    NEEDS_MORE_DOCUMENTS,
    ENHANCED_REVIEW,
    APPROVED,
    REJECTED
}
