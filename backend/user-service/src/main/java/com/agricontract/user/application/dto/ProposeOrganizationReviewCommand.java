package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.ReviewProposal;

import java.util.UUID;

// proposeOrganizationReviewDecision (maker step).
public record ProposeOrganizationReviewCommand(String actorId, UUID idempotencyKey, String reviewId,
                                               ReviewProposal proposal) {
}
