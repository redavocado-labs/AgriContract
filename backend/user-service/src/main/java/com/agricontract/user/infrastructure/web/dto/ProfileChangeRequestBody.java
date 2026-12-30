package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

// Body of requestProfileChange. The contract also has organizationName and taxCode; they are refused until #1141
// builds them, never ignored.
public record ProfileChangeRequestBody(@NotNull @Valid OrganizationBankAccountInput bankAccount) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Only bankAccount can be changed: " + name);
    }
}
