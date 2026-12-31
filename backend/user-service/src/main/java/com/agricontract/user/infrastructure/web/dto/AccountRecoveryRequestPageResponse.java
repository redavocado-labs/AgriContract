package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.PageResult;

import java.util.List;

// Contract AccountRecoveryRequestPage.
public record AccountRecoveryRequestPageResponse(List<AccountRecoveryRequestResponse> content, int page, int size,
                                                 long totalElements, int totalPages) {
    public static AccountRecoveryRequestPageResponse from(PageResult<AccountRecoveryRequestResponse> result) {
        int totalPages = (int) ((result.totalElements() + result.size() - 1) / result.size());
        return new AccountRecoveryRequestPageResponse(result.content(), result.page(), result.size(),
                result.totalElements(), totalPages);
    }
}
