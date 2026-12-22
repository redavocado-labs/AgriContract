package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.OrganizationType;
import com.agricontract.user.domain.model.vo.TradingRole;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

// Contract OrganizationApplicationRequest (additionalProperties: false). The rules between fields (what an
// AUTHORIZED_PERSON must give, the 12-month limit) are the domain's.
public record OrganizationApplicationRequest(
        @NotNull @Pattern(regexp = "^[0-9]{10}(-[0-9]{3})?$") String taxCode,
        @NotNull OrganizationType organizationType,
        @NotNull TradingRole tradingRole,
        @NotNull ApplicantCapacity applicantCapacity,
        @NotEmpty @Size(max = 10) List<@NotNull @Pattern(regexp = UUID_PATTERN) String> documentIds,
        @NotNull Boolean confirmedTaxLookup,
        @Valid LegalRepresentative legalRepresentative,
        Set<OrganizationPermission> requestedPermissions,
        LocalDate authorizationExpiresOn,
        @NotNull @Valid BankAccount bankAccount,
        @NotNull Boolean confirmedBankAccount
) {
    static final String UUID_PATTERN = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    // D149: an email, never a phone.
    public record LegalRepresentative(@NotBlank @Size(max = 200) String fullName,
                                      @NotBlank @Email @Size(min = 5, max = 200) String contact) {
        @JsonAnySetter
        void rejectUnknownProperty(String name, Object value) {
            throw new IllegalArgumentException("Unknown property: legalRepresentative." + name);
        }
    }

    // OrganizationBankAccountInput (D142).
    public record BankAccount(@NotBlank @Size(min = 2, max = 20) String bankCode,
                              @NotNull @Pattern(regexp = "^[0-9]{6,19}$") String accountNumber) {
        @JsonAnySetter
        void rejectUnknownProperty(String name, Object value) {
            throw new IllegalArgumentException("Unknown property: bankAccount." + name);
        }
    }

    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
