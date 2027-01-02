package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RecoveryTicketResponse;

public interface StartRecoveryContactsUseCase {
    RecoveryTicketResponse execute(String newEmail, String newPhone);
}
