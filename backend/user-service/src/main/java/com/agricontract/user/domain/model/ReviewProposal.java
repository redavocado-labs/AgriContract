package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewOutcome;

import java.util.List;
import java.util.Objects;

// The maker's proposal (OrganizationReviewProposal).
public record ReviewProposal(ReviewOutcome outcome, List<ReviewCheck> checks, List<String> requestedDocuments,
                             String reason) {
    public ReviewProposal {
        Objects.requireNonNull(outcome, "outcome");
        checks = List.copyOf(checks);
        requestedDocuments = requestedDocuments == null ? List.of() : List.copyOf(requestedDocuments);
        if (checks.isEmpty()) {
            throw new IllegalArgumentException("checks must list at least one check");
        }
        if (outcome == ReviewOutcome.REQUEST_DOCUMENTS && requestedDocuments.isEmpty()) {
            throw new IllegalArgumentException("requestedDocuments must say what is missing for REQUEST_DOCUMENTS");
        }
        if (outcome == ReviewOutcome.REJECT && (reason == null || reason.isBlank())) {
            throw new IllegalArgumentException("reason is required for REJECT");
        }
    }

    /** True when any source disagreed with the submission, so approving needs an override reason. */
    public boolean hasMismatch() {
        return checks.stream().anyMatch(c -> c.result() == ReviewCheckResult.MISMATCH);
    }
}
