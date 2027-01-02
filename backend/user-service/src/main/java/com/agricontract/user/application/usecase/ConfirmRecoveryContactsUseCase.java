package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.RecoveryTicketResponse;

public interface ConfirmRecoveryContactsUseCase {
    RecoveryTicketResponse execute(String ticketId, String emailCode, String phoneCode);
}
