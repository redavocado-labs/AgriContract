package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AccountRecoveryDecisionRequest(@NotNull Decision decision,
                                             @NotBlank @Size(min = 10, max = 1000) String reason) {
    public enum Decision {
        APPROVE,
        REJECT
    }
}
