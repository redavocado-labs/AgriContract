package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// #993: the column widths of user_profiles (V1), so an oversize value is a 400, not a database error that the
// repository reports as 409 USER_ALREADY_EXISTS. address is TEXT; 1000 keeps it a postal address.
public record RegisterUserRequest(
        @NotBlank @Size(max = 255) String organizationName,
        @NotBlank @Email @Size(max = 255) String email,
        @Size(max = 50) String phone,
        @Size(max = 1000) String address,
        @Size(min = 2, max = 120) String fullName,
        @Pattern(regexp = "^[0-9]{10}(-[0-9]{3})?$") String taxCode,
        BusinessTypeParam businessType
) {
}
