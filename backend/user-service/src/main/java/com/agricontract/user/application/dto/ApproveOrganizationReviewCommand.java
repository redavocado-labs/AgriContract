package com.agricontract.user.application.dto;

import java.util.UUID;

// approveOrganizationReview (checker step).
public record ApproveOrganizationReviewCommand(String actorId, UUID idempotencyKey, String reviewId,
                                               boolean approve, String note, String overrideReason) {
}
