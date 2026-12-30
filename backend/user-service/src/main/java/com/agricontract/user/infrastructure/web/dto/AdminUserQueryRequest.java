package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

// listPendingUsers. sort is a closed list, never a column name.
@Data
public class AdminUserQueryRequest {
    private VerificationStatusParam verificationStatus;

    @Size(min = 1, max = 100)
    private String q;

    private TradingRoleParam role;

    private Sort sort = Sort.OLDEST;

    public enum Sort { OLDEST, NEWEST }

    @Min(0)
    @Max(10000)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 20;
}
