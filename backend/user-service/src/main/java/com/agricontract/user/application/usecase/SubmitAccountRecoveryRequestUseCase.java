package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoverySubmission;

public interface SubmitAccountRecoveryRequestUseCase {
    void execute(AccountRecoverySubmission submission);
}
