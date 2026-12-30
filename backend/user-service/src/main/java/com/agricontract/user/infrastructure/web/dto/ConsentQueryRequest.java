package com.agricontract.user.infrastructure.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

// Query parameters of listMyConsents (code, scopeId) and listMyConsentHistory (all).
@Data
public class ConsentQueryRequest {
    private ConsentCodeParam code;

    @Size(max = 64)
    private String scopeId;

    @Min(0)
    @Max(10000)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 20;
}
