package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// approveOrganizationReview body.
public record OrganizationReviewApprovalRequest(@NotNull Boolean approve,
                                                @Size(max = 1000) String note,
                                                @Size(max = 1000) String overrideReason) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
