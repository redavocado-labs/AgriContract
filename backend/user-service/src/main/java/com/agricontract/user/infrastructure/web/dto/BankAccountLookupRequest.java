package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

// Body of lookupBankAccountName (additionalProperties: false).
public record BankAccountLookupRequest(@NotNull @Valid OrganizationBankAccountInput bankAccount,
                                       @NotNull @Pattern(regexp = "^[0-9]{10}(-[0-9]{3})?$") String taxCode) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
