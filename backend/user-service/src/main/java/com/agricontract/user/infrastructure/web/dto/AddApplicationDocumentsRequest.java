package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

// addOrganizationApplicationDocuments body.
public record AddApplicationDocumentsRequest(
        @NotEmpty @Size(max = 10)
        List<@NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String> documentIds) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
