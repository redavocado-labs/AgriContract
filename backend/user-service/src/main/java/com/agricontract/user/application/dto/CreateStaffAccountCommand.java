package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.Role;

import java.util.UUID;

public record CreateStaffAccountCommand(String actorId, UUID idempotencyKey, String email, String displayName,
                                        Role role) {
}
