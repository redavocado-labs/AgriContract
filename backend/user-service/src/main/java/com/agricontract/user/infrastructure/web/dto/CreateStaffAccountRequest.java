package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.Role;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Contract CreateStaffAccountRequest: role is one staff role; a BUYER or SELLER role is a 400 in the use case.
public record CreateStaffAccountRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 2, max = 120) String displayName,
        @NotNull @JsonDeserialize(using = StrictRoleDeserializer.class) Role role
) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
