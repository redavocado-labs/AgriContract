package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RecoveryContactsRequest(
        @NotBlank @Email @Size(max = 254) String newEmail,
        @NotNull @Pattern(regexp = "^84[0-9]{9,10}$") String newPhone) {
}
