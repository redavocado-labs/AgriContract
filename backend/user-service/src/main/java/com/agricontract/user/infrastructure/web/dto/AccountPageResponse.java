package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.PageResult;

import java.util.List;

// Contract AccountPage: exactly these five fields.
public record AccountPageResponse(List<AccountRowResponse> content, int page, int size, long totalElements,
                                  int totalPages) {

    public static AccountPageResponse from(PageResult<AccountRowResponse> result) {
        return new AccountPageResponse(result.content(), result.page(), result.size(), result.totalElements(),
                (int) Math.ceil((double) result.totalElements() / result.size()));
    }
}
