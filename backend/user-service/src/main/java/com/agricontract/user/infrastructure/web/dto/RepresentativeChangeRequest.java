package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

// submitRepresentativeChange body. newRepresentativeContact is an email (D149).
public record RepresentativeChangeRequest(
        @NotBlank @Size(max = 200) String newRepresentativeName,
        @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String newRepresentativeUserId,
        @Email @Size(max = 200) String newRepresentativeContact,
        @NotEmpty @Size(max = 10)
        List<@NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String> documentIds) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
