package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

public record RecoveryContactsConfirmRequest(
        @NotNull UUID ticketId,
        @NotNull @Pattern(regexp = "^[0-9]{6}$") String emailCode,
        @NotNull @Pattern(regexp = "^[0-9]{6}$") String phoneCode) {
}
