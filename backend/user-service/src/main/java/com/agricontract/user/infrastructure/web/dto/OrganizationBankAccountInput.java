package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Contract OrganizationBankAccountInput (D142, additionalProperties: false).
public record OrganizationBankAccountInput(@NotBlank @Size(min = 2, max = 20) String bankCode,
                                           @NotNull @Pattern(regexp = "^[0-9]{6,19}$") String accountNumber) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: bankAccount." + name);
    }
}
