package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.domain.model.vo.Role;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

// searchAccounts query parameters. q may be empty only with role; the use case checks that and its minimum length.
@Data
public class SearchAccountsRequest {
    @Size(max = 100)
    private String q;

    private Role role;

    @Min(0)
    @Max(10000)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 20;
}
