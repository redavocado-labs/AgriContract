package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Size;

import java.time.Instant;

// Contract InspectorLicenceRequest. As VerifyUserRequest: the expiry key is mandatory (a missing key is 400, never an
// implicit licence with no expiry) and explicit null is the only way to say the licence has no expiry.
public record InspectorLicenceRequest(
        @JsonProperty(required = true)
        @JsonDeserialize(using = StrictInstantDeserializer.class) Instant authorizationExpiresAt,
        @Size(max = 1000) String reason
) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
