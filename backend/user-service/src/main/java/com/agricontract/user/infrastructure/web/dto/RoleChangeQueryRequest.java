package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.util.UUID;

// listRoleChanges query parameters.
@Data
public class RoleChangeQueryRequest {
    private UUID targetUserId;

    @Min(0)
    @Max(10000)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 20;
}
