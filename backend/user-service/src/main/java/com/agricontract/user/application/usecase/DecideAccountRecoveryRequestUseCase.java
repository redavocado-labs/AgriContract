package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.DecideAccountRecoveryCommand;

public interface DecideAccountRecoveryRequestUseCase {
    AccountRecoveryRequestResponse execute(DecideAccountRecoveryCommand command);
}
