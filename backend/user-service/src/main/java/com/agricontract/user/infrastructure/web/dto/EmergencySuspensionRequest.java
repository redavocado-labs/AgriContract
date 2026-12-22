package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// suspendOrganizationMemberEmergency body.
public record EmergencySuspensionRequest(
        @NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String reviewId,
        @NotBlank @Size(min = 10, max = 1000) String reason) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
