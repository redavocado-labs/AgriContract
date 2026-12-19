package com.agricontract.user.application.usecase;

public interface ResubmitKycUseCase {
    void execute(String userId, String idempotencyKey);
}
