package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryDetailResponse;

public interface GetAccountRecoveryRequestUseCase {
    AccountRecoveryDetailResponse execute(String actorId, String actorRole, String requestId);
}
