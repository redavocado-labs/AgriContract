package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Contract StaffLockRequest: the reason is mandatory for lock and unlock.
public record StaffLockRequest(@NotBlank @Size(min = 10, max = 1000) String reason) {
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
