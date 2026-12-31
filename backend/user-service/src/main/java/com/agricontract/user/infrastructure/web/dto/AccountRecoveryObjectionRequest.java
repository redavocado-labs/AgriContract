package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AccountRecoveryObjectionRequest(@NotNull @Size(min = 32, max = 128) String token) {
}
