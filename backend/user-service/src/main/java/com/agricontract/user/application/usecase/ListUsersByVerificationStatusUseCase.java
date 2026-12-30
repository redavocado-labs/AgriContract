package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ListUsersByVerificationStatusCommand;
import com.agricontract.user.application.dto.KycQueueResult;

public interface ListUsersByVerificationStatusUseCase {
    KycQueueResult execute(ListUsersByVerificationStatusCommand command);
}
