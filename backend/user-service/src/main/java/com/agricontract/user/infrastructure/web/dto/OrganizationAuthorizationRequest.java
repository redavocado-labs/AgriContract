package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Set;

public record OrganizationAuthorizationRequest(
        @NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String memberUserId,
        @NotEmpty Set<@NotNull OrganizationPermission> permissions,
        @NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String documentId,
        @Size(max = 100) String letterNumber,
        @NotNull LocalDate expiresOn) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
