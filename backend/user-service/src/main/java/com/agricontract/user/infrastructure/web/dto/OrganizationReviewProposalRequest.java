package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.ReviewCheck;
import com.agricontract.user.domain.model.ReviewProposal;
import com.agricontract.user.domain.model.vo.ReviewCheckResult;
import com.agricontract.user.domain.model.vo.ReviewCheckSubject;
import com.agricontract.user.domain.model.vo.ReviewOutcome;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

// Contract OrganizationReviewProposal.
public record OrganizationReviewProposalRequest(
        @NotNull ReviewOutcome outcome,
        @NotEmpty List<@NotNull @Valid Check> checks,
        List<@NotBlank @Size(max = 300) String> requestedDocuments,
        @Size(max = 1000) String reason
) {
    public record Check(@NotNull ReviewCheckSubject subject,
                        @NotBlank @Size(max = 500) String source,
                        @NotNull ReviewCheckResult result,
                        @NotNull @JsonDeserialize(using = StrictInstantDeserializer.class) Instant checkedAt) {
        @JsonAnySetter
        void rejectUnknownProperty(String name, Object value) {
            throw new IllegalArgumentException("Unknown property: checks[]." + name);
        }
    }

    public ReviewProposal toDomain() {
        return new ReviewProposal(outcome, checks.stream()
                .map(c -> new ReviewCheck(c.subject(), c.source().trim(), c.result(), c.checkedAt())).toList(),
                requestedDocuments, reason == null || reason.isBlank() ? null : reason.trim());
    }

    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
