package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

@Builder
public record RegisterUserCommand(
        @NotBlank String userId,
        @NotBlank String organizationName,
        @NotNull Role role,
        @Email @NotBlank String email,
        String phone,
        String address,
        String fullName,
        String taxCode,
        BusinessType businessType
) {
    public RegisterUserCommand(String userId, String organizationName, Role role, String email, String phone,
                               String address) {
        this(userId, organizationName, role, email, phone, address, null, null, null);
    }
}
