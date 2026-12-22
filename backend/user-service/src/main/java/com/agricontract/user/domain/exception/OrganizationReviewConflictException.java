package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409 on an organization review. SAME_OPERATOR: the checker is the maker (contract approveOrganizationReview).
// ORGANIZATION_REVIEW_STATE_CONFLICT: the review is not at the step the action needs, e.g. the maker's proposal was
// cancelled because the maker was locked (PROPOSER_LOCKED, design §13.1).
@Getter
public class OrganizationReviewConflictException extends RuntimeException {
    public static final String SAME_OPERATOR = "SAME_OPERATOR";
    public static final String STATE_CONFLICT = "ORGANIZATION_REVIEW_STATE_CONFLICT";

    private final String reason;

    public OrganizationReviewConflictException(String reason, String message) {
        super(message);
        this.reason = reason;
    }
}
