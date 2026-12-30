package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record InviteMemberRequest(@NotBlank @Email @Size(max = 255) String email,
                                  @NotEmpty Set<@NotNull OrganizationPermission> permissions) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
