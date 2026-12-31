package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;

public interface ListAccountRecoveryRequestsUseCase {
    PageResult<AccountRecoveryRequestResponse> execute(AccountRecoveryStatus status, int page, int size);
}
