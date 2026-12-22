package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewCheckSubject;

import java.time.Instant;
import java.util.Objects;

// One thing the maker checked: what, against which source, with what result, when (proposeOrganizationReviewDecision).
public record ReviewCheck(ReviewCheckSubject subject, String source, ReviewCheckResult result, Instant checkedAt) {
    public ReviewCheck {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(checkedAt, "checkedAt");
    }
}
