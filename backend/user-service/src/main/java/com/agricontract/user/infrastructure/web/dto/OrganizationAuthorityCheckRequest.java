package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record OrganizationAuthorityCheckRequest(
        @NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String userId,
        @NotNull @Pattern(regexp = OrganizationApplicationRequest.UUID_PATTERN) String organizationId,
        @NotNull OrganizationPermission permission) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
