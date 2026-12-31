package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

// PhoneVerificationRequest: international form without +, e.g. 84912345678.
public record PhoneVerificationRequest(
        @NotNull @Pattern(regexp = "^84[0-9]{9,10}$", message = "phone must look like 84912345678") String phone
) {
}
